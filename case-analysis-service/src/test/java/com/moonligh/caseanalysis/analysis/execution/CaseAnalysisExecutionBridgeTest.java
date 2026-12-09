package com.moonligh.caseanalysis.analysis.execution;

import static org.junit.jupiter.api.Assertions.assertEquals;

import com.moonligh.consult.framework.runtime.contract.StageCodeRegistry;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

class CaseAnalysisExecutionBridgeTest {

    @AfterEach
    void clear() {
        StageCodeRegistry.clearForTest();
    }

    @Test
    void mapsNextStepActionsToStableStages() {
        assertEquals("ANALYSIS_P03", CaseAnalysisExecutionBridge.stageFor("STEP1_NEXT", null));
        assertEquals("ANALYSIS_P04", CaseAnalysisExecutionBridge.stageFor("STEP2_NEXT", null));
        assertEquals("ANALYSIS_P06", CaseAnalysisExecutionBridge.stageFor("STEP3_NEXT", null));
        assertEquals("ANALYSIS_P11", CaseAnalysisExecutionBridge.stageFor("STEP3_NEXT", "P11"));
        assertEquals("ANALYSIS_QUERY_PLAN", CaseAnalysisExecutionBridge.stageFor("STEP3_NEXT", "QUERY_PLAN"));
    }

    @Test
    void frozenContextKeepsTraceAndIdempotency() {
        ExecutionTraceScope.Handle handle = new ExecutionTraceScope.Handle(
                "trace-1", "run-1", null, "tenant-a", "owner-1", "sess-1", "act-1", "STEP1_NEXT",
                new AtomicInteger(), "P03");
        var context = CaseAnalysisExecutionBridge.context(handle, null, "bundle-9");
        assertEquals("run-1", context.runId());
        assertEquals("trace-1", context.traceId());
        assertEquals("act-1", context.idempotencyKey());
        assertEquals("ANALYSIS_P03", context.stageCode());
        assertEquals("bundle-9", context.releaseBundleId());
        assertEquals("sess-1", context.aggregate().aggregateId());
    }
}
