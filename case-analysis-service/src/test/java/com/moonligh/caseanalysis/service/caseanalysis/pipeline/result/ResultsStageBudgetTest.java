package com.moonligh.caseanalysis.service.caseanalysis.pipeline.result;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ResultsStageBudgetTest {

    @Test
    void capsConcurrentPermits() throws Exception {
        ResultsStageBudget budget = new ResultsStageBudget(2, 50);
        assertTrue(budget.tryAcquire());
        assertTrue(budget.tryAcquire());
        assertFalse(budget.tryAcquire());
        budget.release();
        assertTrue(budget.tryAcquire());
        assertEquals(0, budget.availablePermits());
    }

    @Test
    void rejectsAcquireAfterWallClockExpires() throws Exception {
        ResultsStageBudget budget = new ResultsStageBudget(3, 5_000, 30);
        assertTrue(budget.tryAcquire());
        budget.release();
        Thread.sleep(40);
        assertTrue(budget.expired());
        assertFalse(budget.tryAcquire());
    }

    @Test
    void shardFanOutAcquireMatchesFullStageWall() {
        ResultsStageBudget budget = ResultsStageBudget.forShardFanOut(3, 90_000L);
        assertEquals(90_000L, budget.acquireTimeoutMs());
        assertEquals(3, budget.maxConcurrent());
    }
}
