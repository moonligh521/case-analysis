package com.moonligh.caseanalysis.infra.llmusage;

import com.moonligh.caseanalysis.domain.llmusage.enums.LlmCallChannelEnum;
import com.moonligh.caseanalysis.domain.llmusage.enums.LlmCallStageEnum;
import com.moonligh.caseanalysis.domain.llmusage.enums.LlmUsageStatusEnum;
import com.moonligh.caseanalysis.infra.caprompt.PromptSnapshot;
import org.springframework.ai.chat.metadata.Usage;
import org.springframework.ai.support.UsageCalculator;

/**
 * 一次模型调用的 token 明细。
 *
 * @param sessionId    案情分析会话；由 {@link LlmUsageScope#current()} 盖戳，无 scope 时为 null
 * @param attachmentId 材料层附件；由 {@link LlmUsageScope#current()} 盖戳，无 scope 时为 null
 */
public record LlmUsageRecord(
        LlmCallStageEnum stage,
        LlmCallChannelEnum channel,
        String modelName,
        String sessionId,
        String attachmentId,
        String tenantId,
        String aggregateType,
        String aggregateId,
        String runId,
        String platformStageCode,
        String releaseBundleId,
        int promptTokens,
        int completionTokens,
        int totalTokens,
        long durationMs,
        LlmUsageStatusEnum status,
        String errorType,
        String workflowCode,
        String aliasCode,
        String promptVersionNo,
        String promptHash) {

    /** 兼容旧调用：无平台归因、无提示词追溯字段。 */
    public LlmUsageRecord(
            LlmCallStageEnum stage,
            LlmCallChannelEnum channel,
            String modelName,
            String sessionId,
            String attachmentId,
            int promptTokens,
            int completionTokens,
            int totalTokens,
            long durationMs,
            LlmUsageStatusEnum status,
            String errorType) {
        this(
                stage,
                channel,
                modelName,
                sessionId,
                attachmentId,
                null,
                null,
                null,
                null,
                null,
                null,
                promptTokens,
                completionTokens,
                totalTokens,
                durationMs,
                status,
                errorType,
                null,
                null,
                null,
                null);
    }

    /**
     * 由 usage 推导状态与 token。
     * <p>Spring AI 在 API 未返回 usage 时填 {@code EmptyUsage}（三个 0）而非 null，
     * 因此必须用 {@link UsageCalculator#isEmpty} 判定，否则会记成"成功 0 token"，账静默偏小。</p>
     */
    public static LlmUsageRecord of(
            LlmCallStageEnum stage,
            LlmCallChannelEnum channel,
            String modelName,
            Usage usage,
            long durationMs) {
        LlmUsageAttribution attr = LlmUsageScope.current();
        // 未拿到有效 usage：单独记第三态，不伪装成 0 消耗
        // UsageCalculator.isEmpty 对 getTotalTokens()==null 会 NPE（intValue 无空检），须先判空
        if (usage == null || usage.getTotalTokens() == null || UsageCalculator.isEmpty(usage)) {
            return attachPrompt(base(stage, channel, modelName, attr, 0, 0, 0, durationMs,
                    LlmUsageStatusEnum.NO_USAGE, null));
        }
        return attachPrompt(base(
                stage,
                channel,
                modelName,
                attr,
                nz(usage.getPromptTokens()),
                nz(usage.getCompletionTokens()),
                nz(usage.getTotalTokens()),
                durationMs,
                LlmUsageStatusEnum.SUCCESS,
                null));
    }

    /** 调用抛异常：失败也烧 token，必须留痕。 */
    public static LlmUsageRecord failed(
            LlmCallStageEnum stage,
            LlmCallChannelEnum channel,
            String modelName,
            long durationMs,
            Throwable error) {
        LlmUsageAttribution attr = LlmUsageScope.current();
        return attachPrompt(base(
                stage,
                channel,
                modelName,
                attr,
                0,
                0,
                0,
                durationMs,
                LlmUsageStatusEnum.FAILED,
                error == null ? null : error.getClass().getSimpleName()));
    }

    private static LlmUsageRecord base(
            LlmCallStageEnum stage,
            LlmCallChannelEnum channel,
            String modelName,
            LlmUsageAttribution attr,
            int promptTokens,
            int completionTokens,
            int totalTokens,
            long durationMs,
            LlmUsageStatusEnum status,
            String errorType) {
        return new LlmUsageRecord(
                stage,
                channel,
                modelName,
                attr.sessionId(),
                attr.attachmentId(),
                attr.tenantId(),
                attr.aggregateType(),
                attr.aggregateId(),
                attr.runId(),
                attr.stageCode(),
                attr.releaseBundleId(),
                promptTokens,
                completionTokens,
                totalTokens,
                durationMs,
                status,
                errorType,
                null,
                null,
                null,
                null);
    }

    private static LlmUsageRecord attachPrompt(LlmUsageRecord base) {
        PromptSnapshot snap = LlmUsagePromptContext.current();
        if (snap == null || !org.springframework.util.StringUtils.hasText(snap.workflowCode())) {
            return base;
        }
        return new LlmUsageRecord(
                base.stage(),
                base.channel(),
                base.modelName(),
                base.sessionId(),
                base.attachmentId(),
                base.tenantId(),
                base.aggregateType(),
                base.aggregateId(),
                base.runId(),
                base.platformStageCode(),
                base.releaseBundleId(),
                base.promptTokens(),
                base.completionTokens(),
                base.totalTokens(),
                base.durationMs(),
                base.status(),
                base.errorType(),
                snap.workflowCode(),
                snap.traceAliasCode(),
                snap.traceVersionNo(),
                snap.promptHash());
    }

    // 空值归零
    private static int nz(Integer v) {
        return v == null ? 0 : v;
    }
}
