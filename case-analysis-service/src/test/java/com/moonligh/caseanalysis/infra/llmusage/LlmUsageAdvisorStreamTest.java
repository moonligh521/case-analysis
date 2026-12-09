package com.moonligh.caseanalysis.infra.llmusage;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.moonligh.caseanalysis.domain.llmusage.enums.LlmCallChannelEnum;
import com.moonligh.caseanalysis.domain.llmusage.enums.LlmCallStageEnum;
import com.moonligh.caseanalysis.domain.llmusage.enums.LlmUsageStatusEnum;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentMatchers;
import org.mockito.Mockito;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.chat.client.ChatClientRequest;
import org.springframework.ai.chat.client.ChatClientResponse;
import org.springframework.ai.chat.client.advisor.api.StreamAdvisorChain;
import org.springframework.ai.chat.messages.AssistantMessage;
import org.springframework.ai.chat.metadata.ChatResponseMetadata;
import org.springframework.ai.chat.metadata.DefaultUsage;
import org.springframework.ai.chat.metadata.EmptyUsage;
import org.springframework.ai.chat.metadata.Usage;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.ai.chat.model.ChatResponse;
import org.springframework.ai.chat.model.Generation;
import org.springframework.ai.chat.prompt.Prompt;
import reactor.core.publisher.Flux;

/**
 * advisor 流式路径单测。
 */
class LlmUsageAdvisorStreamTest {

    private final List<LlmUsageRecord> recorded = new ArrayList<>();
    private final LlmUsageRecorder recorder = recorded::add;

    private static ChatClientRequest request() {
        return ChatClientRequest.builder().prompt(new Prompt("hi")).build();
    }

    private static ChatClientResponse chunk(Usage usage) {
        ChatResponse chatResponse = new ChatResponse(
                List.of(new Generation(new AssistantMessage("piece"))),
                usage == null
                        ? ChatResponseMetadata.builder().build()
                        : ChatResponseMetadata.builder().usage(usage).build());
        return ChatClientResponse.builder().chatResponse(chatResponse).build();
    }

    private LlmUsageAdvisor advisor() {
        return new LlmUsageAdvisor(
                LlmCallStageEnum.LEGAL_QA, LlmCallChannelEnum.TEXT_CHAT, "qwen-plus", recorder);
    }

    // StreamAdvisorChain 有多个抽象方法（nextStream / getStreamAdvisors / copy），不是函数式接口，
    // 因此不能用 lambda 当桩，这里 mock 掉下游模型调用这一层边界
    private static StreamAdvisorChain streamChain(Flux<ChatClientResponse> upstream) {
        StreamAdvisorChain chain = Mockito.mock(StreamAdvisorChain.class);
        Mockito.when(chain.nextStream(ArgumentMatchers.any())).thenReturn(upstream);
        return chain;
    }

    // usage 只在末包：应只上报一次且取末包数值
    @Test
    void recordsOnceUsingLastChunkUsage() {
        Flux<ChatClientResponse> upstream = Flux.just(
                chunk(null), chunk(null), chunk(new DefaultUsage(77, 88)));

        List<ChatClientResponse> out =
                advisor().adviseStream(request(), streamChain(upstream)).collectList().block();

        assertEquals(3, out.size());
        assertEquals(1, recorded.size());
        LlmUsageRecord r = recorded.get(0);
        assertEquals(LlmUsageStatusEnum.SUCCESS, r.status());
        assertEquals(77, r.promptTokens());
        assertEquals(88, r.completionTokens());
    }

    // 真实 usage 之后又来空 usage 包：不得被覆盖
    @Test
    void emptyUsageChunkDoesNotOverwriteRealUsage() {
        Flux<ChatClientResponse> upstream = Flux.just(
                chunk(new DefaultUsage(55, 66)), chunk(new EmptyUsage()), chunk(null));

        advisor().adviseStream(request(), streamChain(upstream)).collectList().block();

        assertEquals(1, recorded.size());
        assertEquals(LlmUsageStatusEnum.SUCCESS, recorded.get(0).status());
        assertEquals(55, recorded.get(0).promptTokens());
        assertEquals(66, recorded.get(0).completionTokens());
    }

    // 全程无 usage：记 NO_USAGE，且仍只上报一次
    @Test
    void streamWithoutAnyUsageRecordsNoUsageOnce() {
        Flux<ChatClientResponse> upstream = Flux.just(chunk(null), chunk(null));

        advisor().adviseStream(request(), streamChain(upstream)).collectList().block();

        assertEquals(1, recorded.size());
        assertEquals(LlmUsageStatusEnum.NO_USAGE, recorded.get(0).status());
    }

    // 空流：ON_COMPLETE 立即到达，doOnNext 一次都不跑。
    // 这是唯一一条没有任何分片的终止路径，仍必须留下恰好一条 NO_USAGE 记录
    @Test
    void emptyStreamRecordsNoUsageOnce() {
        List<ChatClientResponse> out =
                advisor().adviseStream(request(), streamChain(Flux.empty())).collectList().block();

        assertTrue(out.isEmpty(), "空流不得凭空产出分片");
        assertEquals(1, recorded.size());
        assertEquals(LlmUsageStatusEnum.NO_USAGE, recorded.get(0).status());
    }

    // 流中途出错：记失败且异常原样传播
    @Test
    void streamErrorIsRecordedAsFailedAndPropagated() {
        Flux<ChatClientResponse> upstream = Flux.concat(
                Flux.just(chunk(null)), Flux.error(new IllegalStateException("stream broke")));

        assertThrows(
                IllegalStateException.class,
                () -> advisor().adviseStream(request(), streamChain(upstream)).collectList().block());

        assertEquals(1, recorded.size());
        assertEquals(LlmUsageStatusEnum.FAILED, recorded.get(0).status());
        assertEquals("IllegalStateException", recorded.get(0).errorType());
    }

    // 埋点必须完全透明：交给下游的必须是上游那几个实例、同一顺序
    @Test
    void chunksArePassedThroughUntouched() {
        ChatClientResponse first = chunk(null);
        ChatClientResponse second = chunk(new DefaultUsage(1, 2));

        List<ChatClientResponse> out = advisor()
                .adviseStream(request(), streamChain(Flux.just(first, second)))
                .collectList()
                .block();

        assertEquals(2, out.size());
        assertSame(first, out.get(0));
        assertSame(second, out.get(1));
    }

    // 供应商给的 Usage 实现自己抛异常：采集回调跑在 doOnNext 里，抛出会被 Reactor
    // 经 Operators.onOperatorError 变成下游看到的 onError，等于埋点把业务流打断。
    // 必须兜住：分片全部到齐、正常完成，且照旧留下一条记录
    @Test
    void throwingUsageDoesNotBreakTheStream() {
        ChatClientResponse first = chunk(null);
        ChatClientResponse second = chunk(new ThrowingUsage());

        List<ChatClientResponse> out = assertDoesNotThrow(
                () -> advisor()
                        .adviseStream(request(), streamChain(Flux.just(first, second)))
                        .collectList()
                        .block(),
                "埋点侧的异常不得变成下游的错误信号");

        assertEquals(2, out.size());
        assertSame(first, out.get(0));
        assertSame(second, out.get(1));
        // 取不到 usage 就按无 usage 记，而不是丢掉整条记录
        assertEquals(1, recorded.size());
        assertEquals(LlmUsageStatusEnum.NO_USAGE, recorded.get(0).status());
    }

    // 下游提前取消（前端断连、take(n) 截流）：token 已经烧掉了，仍必须留下且只留一条记录
    @Test
    void cancelledStreamRecordsExactlyOnce() {
        Flux<ChatClientResponse> upstream = Flux.just(
                chunk(new DefaultUsage(12, 34)), chunk(null), chunk(null));

        advisor().adviseStream(request(), streamChain(upstream)).take(1).collectList().block();

        assertEquals(1, recorded.size());
        assertEquals(LlmUsageStatusEnum.SUCCESS, recorded.get(0).status());
        assertEquals(12, recorded.get(0).promptTokens());
    }

    // 同一次 adviseStream 的返回流被重复订阅：仍只上报一条。
    // 这一例专门锁 doFinally 里的 CAS——去掉它就会记两条，把 token 数直接翻倍。
    // （真实链上重订阅根本到不了模型：advisor deque 已被 pop 空，第二次订阅直接报错，
    // 没烧 token 就不该有记录，因此"只一条"也是语义上正确的结果）
    @Test
    void resubscribingTheSameStreamStillRecordsOnce() {
        Flux<ChatClientResponse> out = advisor()
                .adviseStream(request(), streamChain(Flux.just(chunk(new DefaultUsage(9, 9)))));

        out.collectList().block();
        out.collectList().block();

        assertEquals(1, recorded.size());
    }

    // 真实 advisor 链回归：ChatModelStreamAdvisor.getOrder() 同为 LOWEST_PRECEDENCE，
    // 撞序时它会先出栈且从不 delegate，本 advisor 一次都不执行、零记录且不报错。
    // mock 掉 StreamAdvisorChain 的单测直接调 adviseStream，绕过排序，覆盖不到这个失效面。
    @Test
    void advisorRunsInsideRealChatClientStreamChain() throws InterruptedException {
        ChatResponse mid = new ChatResponse(List.of(new Generation(new AssistantMessage("ok"))));
        ChatResponse tail = new ChatResponse(
                List.of(new Generation(new AssistantMessage("!"))),
                ChatResponseMetadata.builder().usage(new DefaultUsage(33, 44)).build());
        // 真链的流式管道会切线程，doFinally 里的上报可能落在 block() 返回之后；
        // 用闭锁等上报到位，否则等于把线程切换误测成"advisor 没执行"
        CountDownLatch reportedOnce = new CountDownLatch(1);
        List<LlmUsageRecord> chainRecorded = new CopyOnWriteArrayList<>();
        LlmUsageAdvisor advisor = new LlmUsageAdvisor(
                LlmCallStageEnum.LEGAL_QA,
                LlmCallChannelEnum.TEXT_CHAT,
                "qwen-plus",
                record -> {
                    chainRecorded.add(record);
                    reportedOnce.countDown();
                });
        ChatClient client = ChatClient.builder(new FixedStreamChatModel(List.of(mid, tail)))
                .defaultAdvisors(advisor)
                .build();

        List<String> chunks = client.prompt().user("hi").stream().content().collectList().block();

        assertEquals(List.of("ok", "!"), chunks);
        assertTrue(reportedOnce.await(5, TimeUnit.SECONDS), "真实链上本 advisor 必须被执行");
        // 闭锁只等到"第一条"就返回，紧跟着断言 size==1 是必然成立的：重复上报的第二条
        // 会晚几微秒落在 Reactor 线程上，"记两条"的回归能从这个缝里溜过去。
        // 静置一小会儿再断言，把这条缝堵掉，同时不引入无界等待
        Thread.sleep(200);
        assertEquals(1, chainRecorded.size(), "真实链上本 advisor 只能记一条");
        LlmUsageRecord r = chainRecorded.get(0);
        assertEquals(LlmUsageStatusEnum.SUCCESS, r.status());
        assertEquals(33, r.promptTokens());
        assertEquals(44, r.completionTokens());
    }

    // 行为不可控的供应商 Usage：getTotalTokens() 直接抛，模拟埋点取值这一步失手
    private static final class ThrowingUsage implements Usage {

        @Override
        public Integer getPromptTokens() {
            return 1;
        }

        @Override
        public Integer getCompletionTokens() {
            return 2;
        }

        @Override
        public Integer getTotalTokens() {
            throw new IllegalStateException("vendor usage blew up");
        }

        @Override
        public Object getNativeUsage() {
            return null;
        }
    }

    // 固定分片的最小 ChatModel，只走流式，不出网、不需要 Spring 上下文
    private record FixedStreamChatModel(List<ChatResponse> chunks) implements ChatModel {

        @Override
        public ChatResponse call(Prompt prompt) {
            throw new UnsupportedOperationException("本桩只用于流式路径");
        }

        @Override
        public Flux<ChatResponse> stream(Prompt prompt) {
            return Flux.fromIterable(this.chunks);
        }
    }
}
