package com.moonligh.caseanalysis.analysis;

import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.Map;

/** 节点运行记录。与快照 nodeRuns 双写，旧会话仍可读快照。 */
public record CaseNodeRun(
        String runId,
        String sessionId,
        String parentRunId,
        String nodeCode,
        String targetType,
        String targetRef,
        String inputRevision,
        String status,
        int attemptNo,
        Instant leaseExpireAt,
        Instant startedAt,
        Instant finishedAt,
        String errorCode,
        String errorMessage,
        String outputRef,
        Map<String, Object> metrics) {

    public static final String QUEUED = "QUEUED";
    public static final String RUNNING = "RUNNING";
    public static final String SUCCEEDED = "SUCCEEDED";
    public static final String FAILED = "FAILED";
    public static final String SUPERSEDED = "SUPERSEDED";
    public static final String FAILED_STALE = "FAILED_STALE";

    public boolean active() {
        return QUEUED.equals(status) || RUNNING.equals(status);
    }

    public CaseNodeRun withStatus(String nextStatus, Instant at) {
        Instant started = startedAt;
        Instant finished = finishedAt;
        if (RUNNING.equals(nextStatus) && started == null) {
            started = at;
        }
        if (!activeStatus(nextStatus)) {
            finished = at;
        }
        return new CaseNodeRun(
                runId,
                sessionId,
                parentRunId,
                nodeCode,
                targetType,
                targetRef,
                inputRevision,
                nextStatus,
                attemptNo,
                RUNNING.equals(nextStatus) ? leaseExpireAt : null,
                started,
                finished,
                errorCode,
                errorMessage,
                outputRef,
                metrics);
    }

    public CaseNodeRun withLease(Instant leaseExpireAt) {
        return new CaseNodeRun(
                runId,
                sessionId,
                parentRunId,
                nodeCode,
                targetType,
                targetRef,
                inputRevision,
                status,
                attemptNo,
                leaseExpireAt,
                startedAt,
                finishedAt,
                errorCode,
                errorMessage,
                outputRef,
                metrics);
    }

    public CaseNodeRun withOutcome(RunOutcome outcome, Instant at, long elapsedMs) {
        Map<String, Object> merged = new LinkedHashMap<>();
        if (metrics != null) {
            merged.putAll(metrics);
        }
        if (outcome != null && outcome.metrics() != null) {
            merged.putAll(outcome.metrics());
        }
        merged.put("elapsedMs", elapsedMs);
        String next = outcome == null || outcome.status() == null ? SUCCEEDED : outcome.status();
        return new CaseNodeRun(
                runId,
                sessionId,
                parentRunId,
                nodeCode,
                targetType,
                targetRef,
                inputRevision,
                next,
                attemptNo,
                null,
                startedAt,
                at,
                outcome == null ? errorCode : outcome.errorCode(),
                outcome == null ? errorMessage : outcome.errorMessage(),
                outcome == null ? outputRef : outcome.outputRef(),
                Map.copyOf(merged));
    }

    private static boolean activeStatus(String status) {
        return QUEUED.equals(status) || RUNNING.equals(status);
    }
}
