package com.moonligh.caseanalysis.analysis;

import java.util.Comparator;
import java.util.List;
import java.util.Set;

/**
 * P06–P10 墙钟预算。五 Tab 并行时墙钟取 max(elapsedMs)，任一节点超过 600s 即失败关闭。
 */
public final class ResultTabRuntimeBudget {

    public static final long WALL_CLOCK_BUDGET_MS = 600_000L;
    /** 单 Tab 硬预算；墙钟仍取并行 max。 */
    public static final long PER_TAB_BUDGET_MS = 180_000L;
    static final Set<String> RESULT_TABS = Set.of("P06", "P07", "P08", "P09", "P10");

    private ResultTabRuntimeBudget() {}

    public static boolean withinPerTab(long elapsedMs) {
        return elapsedMs <= PER_TAB_BUDGET_MS;
    }

    public static long wallClockMs(List<CaseNodeRun> runs) {
        long max = 0L;
        if (runs == null) {
            return 0L;
        }
        for (CaseNodeRun run : runs) {
            if (run == null || !RESULT_TABS.contains(run.nodeCode())) {
                continue;
            }
            max = Math.max(max, elapsedMs(run));
        }
        return max;
    }

    public static boolean withinWallClock(List<CaseNodeRun> runs) {
        return wallClockMs(runs) <= WALL_CLOCK_BUDGET_MS;
    }

    public static List<String> slowestNodeCodes(List<CaseNodeRun> runs, int n) {
        if (runs == null || n <= 0) {
            return List.of();
        }
        return runs.stream()
                .filter(run -> run != null && RESULT_TABS.contains(run.nodeCode()))
                .sorted(Comparator.comparingLong(ResultTabRuntimeBudget::elapsedMs).reversed())
                .map(CaseNodeRun::nodeCode)
                .limit(n)
                .toList();
    }

    private static long elapsedMs(CaseNodeRun run) {
        if (run.metrics() == null) {
            return 0L;
        }
        Object value = run.metrics().get("elapsedMs");
        return value instanceof Number number ? number.longValue() : 0L;
    }
}
