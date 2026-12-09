package com.moonligh.caseanalysis.service.caseanalysis.slo;

import com.moonligh.caseanalysis.domain.caseanalysis.enums.AnalysisDeadlineStatus;
import com.moonligh.caseanalysis.domain.caseanalysis.enums.NodeWorkClass;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class AnalysisRunBudgetTest {

    @Test
    void ladderAndAllowStart() {
        long t0 = 1_000_000L;
        AnalysisRunBudget b = AnalysisRunBudget.forTest(t0, t0);
        assertEquals(AnalysisDeadlineStatus.NORMAL, b.statusAt(t0 + 1000));
        assertTrue(b.allowStartAt(NodeWorkClass.LONG, t0 + 1000));

        assertEquals(AnalysisDeadlineStatus.WARNING_240S, b.statusAt(t0 + 240_000));
        assertEquals(AnalysisDeadlineStatus.NO_NEW_LONG_TASK_260S, b.statusAt(t0 + 260_000));
        assertFalse(b.allowStartAt(NodeWorkClass.LONG, t0 + 260_001));
        assertTrue(b.allowStartAt(NodeWorkClass.SHORT, t0 + 260_001));

        assertEquals(AnalysisDeadlineStatus.FINALIZE_ONLY_280S, b.statusAt(t0 + 280_000));
        assertFalse(b.allowStartAt(NodeWorkClass.SHORT, t0 + 280_001)); // only in-flight / P11 / persist

        assertEquals(AnalysisDeadlineStatus.TIMEOUT_300S, b.statusAt(t0 + 300_000));
    }

    @Test
    void childBudgetRespectsGlobalAndP11Reserve() {
        long t0 = 1_000_000L;
        AnalysisRunBudget b = AnalysisRunBudget.forTest(t0, t0);
        long child = b.childBudgetMsAt(60_000L, 8_000L, t0 + 250_000);
        // remaining 50s, reserve 8s => max 42s
        assertEquals(42_000L, child);
    }
}
