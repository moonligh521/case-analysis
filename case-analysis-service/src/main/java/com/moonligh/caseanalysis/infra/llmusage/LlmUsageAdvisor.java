package com.moonligh.caseanalysis.infra.llmusage;

import com.moonligh.caseanalysis.domain.llmusage.enums.LlmCallChannelEnum;
import com.moonligh.caseanalysis.domain.llmusage.enums.LlmCallStageEnum;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Supplier;
import lombok.extern.log4j.Log4j2;
import org.springframework.ai.chat.client.ChatClientRequest;
import org.springframework.ai.chat.client.ChatClientResponse;
import org.springframework.ai.chat.client.advisor.api.CallAdvisor;
import org.springframework.ai.chat.client.advisor.api.CallAdvisorChain;
import org.springframework.ai.chat.client.advisor.api.StreamAdvisor;
import org.springframework.ai.chat.client.advisor.api.StreamAdvisorChain;
import org.springframework.ai.chat.metadata.Usage;
import org.springframework.ai.chat.model.ChatResponse;
import org.springframework.ai.support.UsageCalculator;
import org.springframework.core.Ordered;
import reactor.core.publisher.Flux;

/**
 * token 采集 advisor。挂在 {@code ChatClient} 上即可拿到完整 {@code ChatResponse}，
 * 调用方用 {@code .call().content()} 丢弃 metadata 不影响采集。
 * <p>工厂每次调用都新建 ChatClient 且从不缓存，因此本实例只服务一次调用，
 * 持有环节标签不会串味。</p>
 * <p>同步路径在业务线程上报；流式路径的上报发生在流终止所在的 Reactor 线程
 * （真实 advisor 链的流式管道会切线程），因此 recorder 实现必须非阻塞。</p>
 */
@Log4j2
public class LlmUsageAdvisor implements CallAdvisor, StreamAdvisor {

    private final LlmCallStageEnum stage;
    private final LlmCallChannelEnum channel;
    private final String modelName;
    private final LlmUsageRecorder recorder;

    /**
     * @param stage     调用环节，为 null 时归入 {@code UNKNOWN}
     * @param channel   调用通道
     * @param modelName 工厂本次实际选中的模型名。<b>不得</b>从响应 metadata 回读：
     *                  DashScope 把 model 写成空串，回读会让明细里的模型名全为空
     * @param recorder  上报口，为 null 时本 advisor 只透传不记录
     */
    public LlmUsageAdvisor(
            LlmCallStageEnum stage,
            LlmCallChannelEnum channel,
            String modelName,
            LlmUsageRecorder recorder) {
        this.stage = stage == null ? LlmCallStageEnum.UNKNOWN : stage;
        this.channel = channel;
        this.modelName = modelName == null ? "" : modelName;
        this.recorder = recorder;
    }

    @Override
    public String getName() {
        return "llmUsageAdvisor";
    }

    @Override
    public int getOrder() {
        // 要贴近模型调用（度量到的耗时不含其他 advisor 开销），但不能直接用 LOWEST_PRECEDENCE：
        // 终端的 ChatModelCallAdvisor / ChatModelStreamAdvisor 正是 LOWEST_PRECEDENCE，而撞序时
        // 谁先出栈是确定的、且确定不利于本 advisor——真正决定先后的是入队那一步而非排序：
        // DefaultChatClient 把终端 advisor 追加到 List 尾部（本 advisor 在前），
        // 随后 DefaultAroundAdvisorChain.Builder.pushAll 用 Deque.push 逐个头插，
        // 列表顺序在此已被反转为 [终端 advisor, 本 advisor]；OrderComparator 是稳定排序，
        // order 相同就原样保留这个反转后的相对顺序，nextCall/nextStream 从头 pop 先拿到终端 advisor。
        // 而终端 advisor 直接调 ChatModel、从不 delegate 给链上后续 advisor，
        // 本 advisor 将一次都不执行——不报错、不打日志，埋点静默失效。减 1 保证排在它外侧。
        return Ordered.LOWEST_PRECEDENCE - 1;
    }

    @Override
    public ChatClientResponse adviseCall(ChatClientRequest request, CallAdvisorChain chain) {
        long startedAt = System.nanoTime();
        // 只有 chain.nextCall 的异常才走失败分支；埋点自身的异常一律由 safeRecord 兜住，
        // 否则埋点出错会吞掉模型已经产出（且已付费）的响应，或抛出主链从未产生的异常
        final ChatClientResponse response;
        try {
            response = chain.nextCall(request);
        } catch (Throwable e) {
            // 失败同样烧 token，记下来再原样抛出。捕到 Throwable 而非 RuntimeException：
            // 被 Error 终止的调用一样已经把 token 烧掉了，只捕 RuntimeException 会静默丢掉这行记录，
            // 也与下层 safeRecord 的 Throwable 宽度不一致。nextCall 不声明受检异常，
            // 故 Java 的精确重抛允许这里直接 throw e，无需给本方法加 throws
            long failedMs = elapsedMs(startedAt);
            safeRecord(() -> LlmUsageRecord.failed(stage, channel, modelName, failedMs, e));
            throw e;
        }
        // 耗时止于模型返回，不含下面的取 usage 与上报开销
        long durationMs = elapsedMs(startedAt);
        safeRecord(() -> LlmUsageRecord.of(stage, channel, modelName, usageOf(response), durationMs));
        return response;
    }

    /**
     * 流式路径采集：分片原样透传，只在流终止时上报一条。
     * <p>三个不变量：元素与终止信号（含原异常实例）与上游完全一致；
     * 完成 / 出错 / 取消三种终止合计只上报一条；耗时从订阅算起。</p>
     */
    @Override
    public Flux<ChatClientResponse> adviseStream(ChatClientRequest request, StreamAdvisorChain chain) {
        // 流式 usage 只在末包出现，中途包为空属正常；沿用 ChatStreamStats 的"覆盖最新"策略
        AtomicReference<Usage> lastUsage = new AtomicReference<>();
        AtomicReference<Throwable> failure = new AtomicReference<>();
        // 完成、出错、取消三条终止路径统一收在 doFinally（单次订阅内它自身只回调一次）；
        // CAS 把"只上报一条"扩到整次 adviseStream，返回流被重复订阅也不会记出第二行——
        // 多记一行就把这张表的 token 数直接放大，而它存在的意义就是数值可信。
        // 真链上重订阅本就到不了模型（advisor deque 已被 pop 空），没烧 token 就不该留记录
        AtomicBoolean reported = new AtomicBoolean();
        Flux<ChatClientResponse> upstream = chain.nextStream(request);
        // nextStream 返回冷流：起点必须放进 defer 里由订阅触发，
        // 否则量到的是"装配到订阅"之间的等待而不是模型调用耗时
        return Flux.defer(() -> {
            long startedAt = System.nanoTime();
            return upstream
                    .doOnNext(response -> rememberUsage(lastUsage, response))
                    .doOnError(failure::set)
                    .doFinally(signal -> {
                        if (!reported.compareAndSet(false, true)) {
                            return;
                        }
                        long elapsed = elapsedMs(startedAt);
                        Throwable error = failure.get();
                        safeRecord(() -> error != null
                                ? LlmUsageRecord.failed(stage, channel, modelName, elapsed, error)
                                : LlmUsageRecord.of(stage, channel, modelName, lastUsage.get(), elapsed));
                    });
        });
    }

    // 只在拿到有效 usage 时覆盖：中途包常带 EmptyUsage，无条件覆盖会把末包真实数值冲掉，账静默偏小。
    // 整个方法体套兜底：本方法跑在 doOnNext 回调里，一旦抛出，Reactor 会经 Operators.onOperatorError
    // 把它变成下游看到的 onError——埋点直接打断业务流。而 usage 由模型供应商实现，
    // getTotalTokens() 之类的 getter 抛什么本类无法约束，故与 safeRecord 同宽度捕 Throwable。
    // 兜住的后果仅是本包 usage 不参与覆盖，业务流不受影响
    private static void rememberUsage(AtomicReference<Usage> lastUsage, ChatClientResponse response) {
        try {
            Usage usage = usageOf(response);
            // 这层判空针对的是已知场景（有实现的 getTotalTokens() 返回 null，
            // 会让 UsageCalculator.isEmpty 抛 NPE），顺序不可调换。
            // 别因为"外面已经 try 住了"把它当冗余删掉：进 catch 就要多打一条无意义的 warn
            if (usage != null && usage.getTotalTokens() != null && !UsageCalculator.isEmpty(usage)) {
                lastUsage.set(usage);
            }
        } catch (Throwable e) {
            log.warn("流式 usage 采集失败，本分片跳过：{}", e.getMessage(), e);
        }
    }

    // 耗时一律用单调时钟换算：System.currentTimeMillis 会被 NTP 校时拨动，
    // 取差值可能偏移甚至为负，而这张明细表将来要支撑计价，负耗时就是脏数据
    private static long elapsedMs(long startedNanos) {
        return TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - startedNanos);
    }

    // 从响应取 usage；缺 metadata 返回 null 由 LlmUsageRecord 判为 NO_USAGE
    private static Usage usageOf(ChatClientResponse response) {
        if (response == null || response.chatResponse() == null) {
            return null;
        }
        ChatResponse chatResponse = response.chatResponse();
        return chatResponse.getMetadata() == null ? null : chatResponse.getMetadata().getUsage();
    }

    // 上报本身也不允许影响主链：记录构造与上报一并兜住
    // 与同包 AsyncJdbcLlmUsageRecorder 一致捕获 Throwable——模型响应已经成功，
    // 不能因为埋点侧的 Error 把这次调用拖失败
    private void safeRecord(Supplier<LlmUsageRecord> recordSupplier) {
        if (recorder == null) {
            return;
        }
        try {
            recorder.record(recordSupplier.get());
        } catch (Throwable e) {
            log.warn("token 明细上报失败：{}", e.getMessage(), e);
        }
    }
}
