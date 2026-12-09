package com.moonligh.caseanalysis.service.caseanalysis.slo;

import com.moonligh.caseanalysis.domain.caseanalysis.enums.AnalysisDeadlineStatus;
import com.moonligh.caseanalysis.domain.caseanalysis.enums.NodeWorkClass;

/**
 * P02–P11 全局墙钟预算（不含 P01）。与阶段级 {@link StageDeadline} 并存。
 */
public final class AnalysisRunBudget {

    public static final long TOTAL_MS = 300_000L;
    public static final long WARNING_MS = 240_000L;
    public static final long NO_NEW_LONG_MS = 260_000L;
    public static final long FINALIZE_ONLY_MS = 280_000L;
    public static final long DEFAULT_P11_RESERVE_MS = 8_000L;

    private final String runId;
    private final long startedAtMs;

    public AnalysisRunBudget(String runId, long startedAtMs) {
        this.runId = runId == null ? "" : runId;
        this.startedAtMs = startedAtMs;
    }

    public static AnalysisRunBudget start(String runId) {
        return new AnalysisRunBudget(runId, System.currentTimeMillis());
    }

    /** Test clock injection. */
    public static AnalysisRunBudget forTest(String runIdIgnored, long startedAtMs) {
        return new AnalysisRunBudget("test", startedAtMs);
    }

    public static AnalysisRunBudget forTest(long startedAtMs, long ignoredClock) {
        return new AnalysisRunBudget("test", startedAtMs);
    }

    public String runId() {
        return runId;
    }

    public long startedAtMs() {
        return startedAtMs;
    }

    public AnalysisDeadlineStatus status() {
        return statusAt(System.currentTimeMillis());
    }

    public AnalysisDeadlineStatus statusAt(long nowMs) {
        long e = nowMs - startedAtMs;
        if (e >= TOTAL_MS) {
            return AnalysisDeadlineStatus.TIMEOUT_300S;
        }
        if (e >= FINALIZE_ONLY_MS) {
            return AnalysisDeadlineStatus.FINALIZE_ONLY_280S;
        }
        if (e >= NO_NEW_LONG_MS) {
            return AnalysisDeadlineStatus.NO_NEW_LONG_TASK_260S;
        }
        if (e >= WARNING_MS) {
            return AnalysisDeadlineStatus.WARNING_240S;
        }
        return AnalysisDeadlineStatus.NORMAL;
    }

    public long remainingMs() {
        return remainingMsAt(System.currentTimeMillis());
    }

    public long remainingMsAt(long nowMs) {
        return Math.max(0L, TOTAL_MS - (nowMs - startedAtMs));
    }

    public boolean allowStart(NodeWorkClass workClass) {
        return allowStartAt(workClass, System.currentTimeMillis());
    }

    public boolean allowStartAt(NodeWorkClass workClass, long nowMs) {
        AnalysisDeadlineStatus s = statusAt(nowMs);
        if (s == AnalysisDeadlineStatus.TIMEOUT_300S || s == AnalysisDeadlineStatus.FINALIZE_ONLY_280S) {
            return false;
        }
        if (s == AnalysisDeadlineStatus.NO_NEW_LONG_TASK_260S) {
            return workClass == NodeWorkClass.SHORT;
        }
        return true;
    }

    public long childBudgetMs(long configuredMaxMs, long reserveForP11Ms) {
        return childBudgetMsAt(configuredMaxMs, reserveForP11Ms, System.currentTimeMillis());
    }

    public long childBudgetMsAt(long configuredMaxMs, long reserveForP11Ms, long nowMs) {
        long rem = remainingMsAt(nowMs);
        long usable = Math.max(0L, rem - Math.max(0L, reserveForP11Ms));
        return Math.max(0L, Math.min(Math.max(1L, configuredMaxMs), usable));
    }
}
