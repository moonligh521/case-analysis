package com.moonligh.caseanalysis.analysis.execution;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.moonligh.consult.framework.runtime.evaluation.EvaluationStageCodes;
import com.moonligh.consult.framework.runtime.evaluation.InMemoryEvaluationPort;
import org.junit.jupiter.api.Test;

class CaseAnalysisEvaluationPlatformAdapterTest {

    @Test
    void mapsLegacyCheckpointsToStableStageCodes() {
        assertEquals(EvaluationStageCodes.ANALYSIS_SYNC, CaseAnalysisEvaluationPlatformAdapter.stageCode(1));
        assertEquals(EvaluationStageCodes.ANALYSIS_ORGANIZE, CaseAnalysisEvaluationPlatformAdapter.stageCode(2));
        assertEquals(EvaluationStageCodes.ANALYSIS_RESULT_JUDGMENT, CaseAnalysisEvaluationPlatformAdapter.stageCode(6));
        assertEquals(EvaluationStageCodes.ANALYSIS_RESULT_EXTEND, CaseAnalysisEvaluationPlatformAdapter.stageCode(10));
    }

    @Test
    void writeFailureDoesNotThrow() {
        InMemoryEvaluationPort port = new InMemoryEvaluationPort();
        port.failNextWrite();
        CaseAnalysisEvaluationPlatformAdapter adapter = new CaseAnalysisEvaluationPlatformAdapter(port, true);
        adapter.record("sess-1", 1, "run-1", "lawyer-6d", "PENDING");
        assertTrue(port.findByAggregate("demo-tenant", "CASE_ANALYSIS", "sess-1").isEmpty());
    }
}
