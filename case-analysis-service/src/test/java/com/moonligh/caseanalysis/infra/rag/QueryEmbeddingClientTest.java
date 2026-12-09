package com.moonligh.caseanalysis.infra.rag;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.moonligh.caseanalysis.domain.llmusage.enums.LlmCallChannelEnum;
import com.moonligh.caseanalysis.domain.llmusage.enums.LlmCallStageEnum;
import com.moonligh.caseanalysis.domain.llmusage.enums.LlmUsageStatusEnum;
import com.moonligh.caseanalysis.infra.llmusage.LlmUsageRecord;
import com.moonligh.caseanalysis.infra.llmusage.LlmUsageRecorder;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;
import org.springframework.ai.chat.metadata.DefaultUsage;
import org.springframework.ai.chat.metadata.EmptyUsage;
import org.springframework.ai.chat.metadata.Usage;
import org.springframework.ai.embedding.Embedding;
import org.springframework.ai.embedding.EmbeddingModel;
import org.springframework.ai.embedding.EmbeddingResponse;
import org.springframework.ai.embedding.EmbeddingResponseMetadata;
import org.springframework.test.util.ReflectionTestUtils;

/**
 * 向量化 token 采集单测。
 */
class QueryEmbeddingClientTest {

    // 上报方彻底罢工的场景：埋点必须完全兜住，不得渗到检索结果上
    private static final LlmUsageRecorder THROWING_RECORDER = r -> {
        throw new IllegalStateException("recorder down");
    };

    private final List<LlmUsageRecord> recorded = new ArrayList<>();
    private final LlmUsageRecorder recorder = recorded::add;
    private final EmbeddingModel embeddingModel = Mockito.mock(EmbeddingModel.class);

    private static EmbeddingResponse responseWith(Usage usage) {
        EmbeddingResponseMetadata meta = new EmbeddingResponseMetadata();
        meta.setUsage(usage);
        return new EmbeddingResponse(List.of(new Embedding(new float[] {0.1f, 0.2f}, 0)), meta);
    }

    private QueryEmbeddingClient client() {
        return clientWith(recorder);
    }

    private QueryEmbeddingClient clientWith(LlmUsageRecorder recorder) {
        return new QueryEmbeddingClient(embeddingModel, recorder);
    }

    // 向量化成功时上报 token，并照常返回向量
    @Test
    void embeddingRecordsUsageAndStillReturnsVector() {
        when(embeddingModel.embedForResponse(anyList())).thenReturn(responseWith(new DefaultUsage(42, 0)));

        Optional<List<Float>> vector = client().embed("买卖合同纠纷", 7L);

        assertTrue(vector.isPresent());
        assertEquals(2, vector.get().size());
        assertEquals(1, recorded.size());
        LlmUsageRecord r = recorded.get(0);
        assertEquals(LlmCallStageEnum.QUERY_EMBEDDING, r.stage());
        assertEquals(LlmCallChannelEnum.EMBEDDING, r.channel());
        assertEquals(LlmUsageStatusEnum.SUCCESS, r.status());
        assertEquals(42, r.promptTokens());
    }

    // 向量化失败时记失败，且沿用既有的"返回 empty"行为，不外抛
    @Test
    void embeddingFailureIsRecordedAndStillReturnsEmpty() {
        when(embeddingModel.embedForResponse(anyList()))
                .thenThrow(new IllegalStateException("embedding down"));

        Optional<List<Float>> vector = client().embed("买卖合同纠纷", 7L);

        assertTrue(vector.isEmpty());
        assertEquals(1, recorded.size());
        assertEquals(LlmUsageStatusEnum.FAILED, recorded.get(0).status());
        assertEquals("IllegalStateException", recorded.get(0).errorType());
    }

    // 空文本不触发调用也不上报
    @Test
    void blankTextSkipsCallAndRecording() {
        assertTrue(client().embed("  ", 7L).isEmpty());

        assertEquals(0, recorded.size());
        verify(embeddingModel, never()).embedForResponse(anyList());
    }

    // API 未返回 usage 时 Spring AI 填 EmptyUsage，须记第三态而非"成功 0 token"
    @Test
    void missingUsageIsRecordedAsNoUsageNotZeroTokenSuccess() {
        when(embeddingModel.embedForResponse(anyList())).thenReturn(responseWith(new EmptyUsage()));

        assertTrue(client().embed("买卖合同纠纷", 7L).isPresent());

        assertEquals(1, recorded.size());
        assertEquals(LlmUsageStatusEnum.NO_USAGE, recorded.get(0).status());
        assertEquals(0, recorded.get(0).totalTokens());
    }

    // 模型名取自 DashScope 配置项，而非响应 metadata（DashScope 会把 model 写成空串）
    @Test
    void modelNameComesFromConfiguredOptionAndNotFromMetadata() {
        EmbeddingResponseMetadata meta = new EmbeddingResponseMetadata();
        meta.setUsage(new DefaultUsage(42, 0));
        meta.setModel("");
        EmbeddingResponse response =
                new EmbeddingResponse(List.of(new Embedding(new float[] {0.1f}, 0)), meta);
        when(embeddingModel.embedForResponse(anyList())).thenReturn(response);
        QueryEmbeddingClient client = client();
        ReflectionTestUtils.setField(client, "embeddingModelName", "text-embedding-v4");

        client.embed("买卖合同纠纷", 7L);

        assertEquals("text-embedding-v4", recorded.get(0).modelName());
    }

    // 结果为空：只回落空检索，且仍只记一条（getResults 为空时不得再走失败分支重复上报）
    @Test
    void emptyResultFallsBackToEmptyWithSingleRecord() {
        EmbeddingResponseMetadata meta = new EmbeddingResponseMetadata();
        meta.setUsage(new DefaultUsage(42, 0));
        when(embeddingModel.embedForResponse(anyList()))
                .thenReturn(new EmbeddingResponse(List.of(), meta));

        assertTrue(client().embed("买卖合同纠纷", 7L).isEmpty());

        assertEquals(1, recorded.size());
        assertEquals(LlmUsageStatusEnum.SUCCESS, recorded.get(0).status());
    }

    // 上报方抛异常时，向量必须原样返回：埋点失败不得吞掉已经付费的结果
    @Test
    void throwingRecorderStillReturnsVector() {
        when(embeddingModel.embedForResponse(anyList())).thenReturn(responseWith(new DefaultUsage(42, 0)));

        Optional<List<Float>> vector = clientWith(THROWING_RECORDER).embed("买卖合同纠纷", 7L);

        assertTrue(vector.isPresent());
        assertEquals(2, vector.get().size());
    }

    // 未配置上报方（recorder 为 null）时检索照常
    @Test
    void nullRecorderStillReturnsVector() {
        when(embeddingModel.embedForResponse(anyList())).thenReturn(responseWith(new DefaultUsage(42, 0)));

        assertTrue(clientWith(null).embed("买卖合同纠纷", 7L).isPresent());
    }

    // 耗时必须真实覆盖模型调用：桩睡 30ms，记录值不应明显小于它
    @Test
    void durationIsRecorded() {
        when(embeddingModel.embedForResponse(anyList())).thenAnswer(invocation -> {
            Thread.sleep(30);
            return responseWith(new DefaultUsage(42, 0));
        });

        client().embed("买卖合同纠纷", 7L);

        long durationMs = recorded.get(0).durationMs();
        assertTrue(durationMs >= 25, "耗时应覆盖模型调用耗时，实际 " + durationMs + "ms");
    }
}
