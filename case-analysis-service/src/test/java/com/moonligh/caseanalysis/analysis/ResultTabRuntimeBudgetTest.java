package com.moonligh.caseanalysis.analysis;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

class ResultTabRuntimeBudgetTest {

    @Test
    void parallelFiveTabsUnder600sAreWithinWallClockBudget() {
        List<CaseNodeRun> runs = List.of(
                tab("P06", 90_000),
                tab("P07", 80_000),
                tab("P08", 120_000),
                tab("P09", 70_000),
                tab("P10", 60_000));
        assertTrue(ResultTabRuntimeBudget.withinWallClock(runs));
        assertEquals(120_000L, ResultTabRuntimeBudget.wallClockMs(runs));
        assertEquals(List.of("P08"), ResultTabRuntimeBudget.slowestNodeCodes(runs, 1));
    }

    @Test
    void singleTabOver600sFailsClosed() {
        List<CaseNodeRun> runs = List.of(tab("P08", 600_001));
        assertFalse(ResultTabRuntimeBudget.withinWallClock(runs));
        assertEquals("P08", ResultTabRuntimeBudget.slowestNodeCodes(runs, 1).get(0));
    }

    private static CaseNodeRun tab(String node, long elapsedMs) {
        Instant now = Instant.parse("2026-09-02T10:00:00Z");
        return new CaseNodeRun(
                "run-" + node,
                "sess-1",
                null,
                node,
                "TAB",
                "tab=" + node,
                "fact-v1",
                CaseNodeRun.SUCCEEDED,
                1,
                null,
                now,
                now.plusMillis(elapsedMs),
                null,
                null,
                null,
                Map.of("elapsedMs", elapsedMs));
    }
}
