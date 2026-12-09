package com.moonligh.caseanalysis.infra.llmusage;

/**
 * 一次模型调用的业务归因。字段均可空：空表示当前线程没有打开对应 scope。
 */
public record LlmUsageAttribution(
        String tenantId,
        String aggregateType,
        String aggregateId,
        String runId,
        String stageCode,
        String releaseBundleId,
        String sessionId,
        String attachmentId) {

    public LlmUsageAttribution(String sessionId, String attachmentId) {
        this(null, null, sessionId, null, null, null, sessionId, attachmentId);
    }

    public static LlmUsageAttribution session(String sessionId) {
        return of(sessionId, null);
    }

    public static LlmUsageAttribution attachment(String attachmentId) {
        return of(null, attachmentId);
    }

    public static LlmUsageAttribution of(String sessionId, String attachmentId) {
        String sid = blankToNull(sessionId);
        return new LlmUsageAttribution(null, null, sid, null, null, null, sid, blankToNull(attachmentId));
    }

    public static LlmUsageAttribution fromExecution(
            String tenantId,
            String aggregateType,
            String aggregateId,
            String runId,
            String stageCode,
            String releaseBundleId,
            String attachmentId) {
        return new LlmUsageAttribution(
                blankToNull(tenantId),
                blankToNull(aggregateType),
                blankToNull(aggregateId),
                blankToNull(runId),
                blankToNull(stageCode),
                blankToNull(releaseBundleId),
                blankToNull(aggregateId),
                blankToNull(attachmentId));
    }

    public LlmUsageAttribution withAttachment(String nextAttachmentId) {
        return new LlmUsageAttribution(
                tenantId, aggregateType, aggregateId, runId, stageCode, releaseBundleId,
                sessionId, blankToNull(nextAttachmentId));
    }

    private static String blankToNull(String s) {
        return s == null || s.isBlank() ? null : s.trim();
    }
}
