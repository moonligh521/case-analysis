package com.moonligh.caseanalysis.infra.config;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.concurrent.ExecutorService;
import java.util.concurrent.ThreadPoolExecutor;
import org.junit.jupiter.api.Test;

class CaseAnalysisExecutionConfigTest {

    @Test
    void dedicatedPoolsMatchStageBSizing() {
        CaseAnalysisExecutionConfig config = new CaseAnalysisExecutionConfig();
        assertPool(config.caseOcrExecutor(), 4, 8, 100);
        assertPool(config.caseSummaryExecutor(), 4, 8, 100);
        assertPool(config.caseResultExecutor(), 8, 16, 200);
    }

    private static void assertPool(ExecutorService executor, int core, int max, int queue) {
        ThreadPoolExecutor raw = (ThreadPoolExecutor) executor;
        assertEquals(core, raw.getCorePoolSize());
        assertEquals(max, raw.getMaximumPoolSize());
        assertEquals(queue, raw.getQueue().remainingCapacity());
        raw.shutdown();
    }
}
