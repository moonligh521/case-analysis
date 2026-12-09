package com.moonligh.caseanalysis.analysis;

/** 入队一条节点运行。相同 session+node+target+inputRevision 只能有一个活跃 run。 */
public record NodeRunCommand(
        String sessionId,
        String nodeCode,
        String targetType,
        String targetRef,
        String inputRevision,
        String parentRunId,
        String traceId,
        String actionId,
        String tenantId,
        String ownerId) {

    public NodeRunCommand(
            String sessionId,
            String nodeCode,
            String targetType,
            String targetRef,
            String inputRevision,
            String parentRunId) {
        this(sessionId, nodeCode, targetType, targetRef, inputRevision, parentRunId, null, null, null, null);
    }

    public NodeRunCommand withTrace(String nextTraceId, String nextActionId, String nextTenantId, String nextOwnerId) {
        return new NodeRunCommand(
                sessionId, nodeCode, targetType, targetRef, inputRevision, parentRunId,
                nextTraceId, nextActionId, nextTenantId, nextOwnerId);
    }
}
