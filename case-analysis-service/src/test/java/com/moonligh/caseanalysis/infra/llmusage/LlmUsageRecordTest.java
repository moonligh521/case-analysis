package com.moonligh.caseanalysis.infra.llmusage;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

import com.moonligh.caseanalysis.domain.llmusage.enums.LlmCallChannelEnum;
import com.moonligh.caseanalysis.domain.llmusage.enums.LlmCallStageEnum;
import com.moonligh.caseanalysis.domain.llmusage.enums.LlmUsageStatusEnum;
import org.junit.jupiter.api.Test;
import org.springframework.ai.chat.metadata.DefaultUsage;
import org.springframework.ai.chat.metadata.EmptyUsage;
import org.springframework.ai.chat.metadata.Usage;

/**
 * token 明细载体单测：重点是 Usage → 状态的判定。
 */
class LlmUsageRecordTest {

    // 有效 usage 记为成功并逐项落数
    @Test
    void validUsageBecomesSuccessWithTokens() {
        LlmUsageRecord r = LlmUsageRecord.of(
                LlmCallStageEnum.CA_P03,
                LlmCallChannelEnum.TEXT_CHAT,
                "qwen-plus",
                new DefaultUsage(120, 340),
                1500L);

        assertEquals(LlmUsageStatusEnum.SUCCESS, r.status());
        assertEquals(120, r.promptTokens());
        assertEquals(340, r.completionTokens());
        assertEquals(460, r.totalTokens());
        assertEquals(1500L, r.durationMs());
        assertEquals("qwen-plus", r.modelName());
        assertNull(r.errorType());
    }

    // EmptyUsage 必须记为 NO_USAGE，而不是"成功 0 token"
    @Test
    void emptyUsageBecomesNoUsageNotZeroTokenSuccess() {
        LlmUsageRecord r = LlmUsageRecord.of(
                LlmCallStageEnum.OCR_PAGE,
                LlmCallChannelEnum.MULTIMODAL,
                "qwen3.8-max",
                new EmptyUsage(),
                800L);

        assertEquals(LlmUsageStatusEnum.NO_USAGE, r.status());
        assertEquals(0, r.totalTokens());
    }

    // usage 为 null 同样记为 NO_USAGE
    @Test
    void nullUsageBecomesNoUsage() {
        LlmUsageRecord r = LlmUsageRecord.of(
                LlmCallStageEnum.OCR_LAYOUT, LlmCallChannelEnum.MULTIMODAL, "qwen-vl-max", null, 10L);

        assertEquals(LlmUsageStatusEnum.NO_USAGE, r.status());
    }

    // getTotalTokens()==null 时 isEmpty 会 NPE，须记为 NO_USAGE 而非抛异常
    @Test
    void nullTotalTokensBecomesNoUsageWithoutNpe() {
        LlmUsageRecord r = LlmUsageRecord.of(
                LlmCallStageEnum.CA_P03,
                LlmCallChannelEnum.TEXT_CHAT,
                "qwen-plus",
                new NullTokenUsage(),
                500L);

        assertEquals(LlmUsageStatusEnum.NO_USAGE, r.status());
        assertEquals(0, r.promptTokens());
        assertEquals(0, r.completionTokens());
        assertEquals(0, r.totalTokens());
    }

    // 失败记录带异常简名，token 归零
    @Test
    void failedRecordCarriesExceptionSimpleName() {
        LlmUsageRecord r = LlmUsageRecord.failed(
                LlmCallStageEnum.CA_P04,
                LlmCallChannelEnum.TEXT_CHAT,
                "farui-plus",
                2000L,
                new IllegalStateException("boom"));

        assertEquals(LlmUsageStatusEnum.FAILED, r.status());
        assertEquals("IllegalStateException", r.errorType());
        assertEquals(0, r.totalTokens());
        assertEquals(2000L, r.durationMs());
    }

    @Test
    void ofStampsSessionFromScope() {
        LlmUsageScope.runWith(LlmUsageAttribution.session("sess-1"), () -> {
            LlmUsageRecord r = LlmUsageRecord.of(
                    LlmCallStageEnum.CA_P03, LlmCallChannelEnum.TEXT_CHAT, "qwen-plus",
                    new DefaultUsage(1, 2), 10L);
            assertEquals("sess-1", r.sessionId());
            return null;
        });
    }

    @Test
    void ofStampsPlatformAttributionFromScope() {
        LlmUsageScope.runWith(
                LlmUsageAttribution.fromExecution(
                        "tenant-a", "CASE_ANALYSIS", "sess-9", "run-9", "ANALYSIS_P05", "bundle-9", null),
                () -> {
                    LlmUsageRecord r = LlmUsageRecord.of(
                            LlmCallStageEnum.CA_P05,
                            LlmCallChannelEnum.TEXT_CHAT,
                            "qwen-plus",
                            new DefaultUsage(1, 2),
                            10L);
                    assertEquals("tenant-a", r.tenantId());
                    assertEquals("CASE_ANALYSIS", r.aggregateType());
                    assertEquals("sess-9", r.aggregateId());
                    assertEquals("run-9", r.runId());
                    assertEquals("ANALYSIS_P05", r.platformStageCode());
                    assertEquals("bundle-9", r.releaseBundleId());
                    assertEquals("sess-9", r.sessionId());
                    return null;
                });
    }

    @Test
    void failedStampsAttachmentFromScope() {
        LlmUsageScope.runWith(LlmUsageAttribution.attachment("att-1"), () -> {
            LlmUsageRecord r = LlmUsageRecord.failed(
                    LlmCallStageEnum.OCR_PAGE, LlmCallChannelEnum.MULTIMODAL, "qwen-vl",
                    5L, new RuntimeException("x"));
            assertEquals("att-1", r.attachmentId());
            return null;
        });
    }

    @Test
    void ofAttachesPromptFromContext() {
        var snap = new com.moonligh.caseanalysis.infra.caprompt.PromptSnapshot(
                "WF_MATERIAL", "MAT_ORGANIZE", "V2.0", "hash", "sys", "user", null, null,
                "MAT_ORGANIZE_USER", "V1.3");
        LlmUsagePromptContext.runWith(snap, () -> {
            LlmUsageRecord r = LlmUsageRecord.of(
                    LlmCallStageEnum.MATERIAL_ORGANIZE,
                    LlmCallChannelEnum.TEXT_CHAT,
                    "qwen-plus",
                    new DefaultUsage(1, 2),
                    10L);
            assertEquals("WF_MATERIAL", r.workflowCode());
            assertEquals("MAT_ORGANIZE+MAT_ORGANIZE_USER", r.aliasCode());
            assertEquals("V2.0+V1.3", r.promptVersionNo());
            assertEquals("hash", r.promptHash());
            return null;
        });
    }

    /** 模拟 API 未返回 token 字段时部分 Usage 实现的三项均为 null。 */
    private static final class NullTokenUsage implements Usage {
        @Override
        public Integer getPromptTokens() {
            return null;
        }

        @Override
        public Integer getCompletionTokens() {
            return null;
        }

        @Override
        public Integer getTotalTokens() {
            return null;
        }

        @Override
        public Object getNativeUsage() {
            return null;
        }
    }
}
