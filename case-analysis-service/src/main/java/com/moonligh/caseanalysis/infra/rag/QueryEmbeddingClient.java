package com.moonligh.caseanalysis.infra.rag;

import com.moonligh.caseanalysis.domain.llmusage.enums.LlmCallChannelEnum;
import com.moonligh.caseanalysis.domain.llmusage.enums.LlmCallStageEnum;
import com.moonligh.caseanalysis.infra.llmusage.LlmUsageRecord;
import com.moonligh.caseanalysis.infra.llmusage.LlmUsageRecorder;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.TimeUnit;
import java.util.function.Supplier;
import lombok.RequiredArgsConstructor;
import lombok.extern.log4j.Log4j2;
import org.springframework.ai.chat.metadata.Usage;
import org.springframework.ai.embedding.Embedding;
import org.springframework.ai.embedding.EmbeddingModel;
import org.springframework.ai.embedding.EmbeddingResponse;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

/**
 * Query 向量化：使用 Spring AI Alibaba 自动配置的 {@link EmbeddingModel}（DashScope）。
 * <p>模型名由 {@code spring.ai.dashscope.embedding.options.model} 决定，须与 Milvus 入库模型一致。</p>
 * <p>向量化不经 {@code ChatClient}，采集 advisor 覆盖不到，故在此手工上报 token。</p>
 */
@Log4j2
@Component
@RequiredArgsConstructor
public class QueryEmbeddingClient {

    private final EmbeddingModel embeddingModel;
    private final LlmUsageRecorder usageRecorder;

    /**
     * 本次实际使用的向量化模型名。取配置项而非响应 metadata：DashScope 侧的 model 字段不可信，
     * 回读会让明细里的模型名为空。缺省值与 starter 自身的 {@code DEFAULT_EMBEDDING_MODEL} 保持一致，
     * 未显式配置时记录的仍是真正生效的模型。
     */
    @Value("${spring.ai.dashscope.embedding.options.model:text-embedding-v3}")
    private String embeddingModelName;

    /**
     * 向量化查询文本；失败返回 empty（上层按空检索处理）。
     *
     * @param embeddingModelId 知识库侧模型 ID（仅日志；实际模型走 DashScope 自动配置）
     */
    public Optional<List<Float>> embed(String text, Long embeddingModelId) {
        if (!StringUtils.hasText(text)) {
            return Optional.empty();
        }
        long startedAt = System.nanoTime();
        final EmbeddingResponse response;
        try {
            // 取完整响应而非 float[]：embed(String) 只回向量，usage 随 metadata 一起被丢掉。
            // 两者对 EmbeddingModel.call 的入参完全相同，除多暴露 metadata 外没有行为差异
            response = embeddingModel.embedForResponse(List.of(text));
        } catch (Exception e) {
            long failedMs = elapsedMs(startedAt);
            safeRecord(() -> LlmUsageRecord.failed(
                    LlmCallStageEnum.QUERY_EMBEDDING, LlmCallChannelEnum.EMBEDDING,
                    modelName(), failedMs, e));
            log.warn("query 向量化失败（DashScope），modelId={}, message={}",
                    embeddingModelId, e.getMessage());
            return Optional.empty();
        } catch (Throwable t) {
            // 被 Error 终止的调用一样把 token 烧掉了，留痕后原样上抛：
            // 改造前 Error 也不被拦截，埋点不得改变这一点
            long failedMs = elapsedMs(startedAt);
            safeRecord(() -> LlmUsageRecord.failed(
                    LlmCallStageEnum.QUERY_EMBEDDING, LlmCallChannelEnum.EMBEDDING,
                    modelName(), failedMs, t));
            throw t;
        }
        // 耗时止于模型返回，不含下面的取 usage 与上报开销
        long durationMs = elapsedMs(startedAt);
        safeRecord(() -> LlmUsageRecord.of(
                LlmCallStageEnum.QUERY_EMBEDDING, LlmCallChannelEnum.EMBEDDING,
                modelName(), usageOf(response), durationMs));
        return toVector(response, embeddingModelId);
    }

    // 响应 → 向量；空结果回落空检索，与改造前"拿不到向量就当空"的行为一致
    private Optional<List<Float>> toVector(EmbeddingResponse response, Long embeddingModelId) {
        float[] vector = firstVector(response);
        if (vector == null || vector.length == 0) {
            log.warn("DashScope embedding 返回空向量，modelId={}", embeddingModelId);
            return Optional.empty();
        }
        List<Float> out = new ArrayList<>(vector.length);
        for (float v : vector) {
            out.add(v);
        }
        log.info("query 向量化完成（DashScope EmbeddingModel），modelId={}, dim={}",
                embeddingModelId, out.size());
        return Optional.of(out);
    }

    // 不用 EmbeddingResponse.getResult()：结果为空时它断言失败抛 IllegalArgumentException，
    // 那会让一次已上报的成功调用又走到失败分支上，同一次调用记出两条明细
    private static float[] firstVector(EmbeddingResponse response) {
        if (response == null) {
            return null;
        }
        List<Embedding> results = response.getResults();
        if (results == null || results.isEmpty() || results.get(0) == null) {
            return null;
        }
        return results.get(0).getOutput();
    }

    // 从响应取 usage；缺 metadata 返回 null 由 LlmUsageRecord 判为 NO_USAGE
    private static Usage usageOf(EmbeddingResponse response) {
        if (response == null || response.getMetadata() == null) {
            return null;
        }
        return response.getMetadata().getUsage();
    }

    // 未配置时也不落 null，与 LlmUsageAdvisor 的处理保持一致
    private String modelName() {
        return StringUtils.hasText(embeddingModelName) ? embeddingModelName : "";
    }

    // 埋点是旁路：记录构造与上报一并兜住，不得影响检索主链。
    // 与 LlmUsageAdvisor.safeRecord 同宽度捕 Throwable——向量已经拿到（且已付费），
    // 不能因为埋点侧的问题把这次检索拖失败
    private void safeRecord(Supplier<LlmUsageRecord> recordSupplier) {
        if (usageRecorder == null) {
            return;
        }
        try {
            usageRecorder.record(recordSupplier.get());
        } catch (Throwable e) {
            log.warn("向量化 token 明细上报失败：{}", e.getMessage(), e);
        }
    }

    // 耗时一律用单调时钟：System.currentTimeMillis 会被 NTP 校时拨动，取差值可能为负
    private static long elapsedMs(long startedNanos) {
        return TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - startedNanos);
    }
}
