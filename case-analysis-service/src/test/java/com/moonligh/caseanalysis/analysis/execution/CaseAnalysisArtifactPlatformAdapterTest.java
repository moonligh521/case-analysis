package com.moonligh.caseanalysis.analysis.execution;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;

import org.junit.jupiter.api.Test;

class CaseAnalysisArtifactPlatformAdapterTest {

    @Test
    void observationFailureDoesNotEscape() {
        CaseAnalysisArtifactPlatformAdapter adapter = new CaseAnalysisArtifactPlatformAdapter(null, true);
        assertDoesNotThrow(() -> adapter.record("run-1", "FACT_COVERAGE", "obj-1", "{}"));
        CaseAnalysisToolPlatformAdapter tools = new CaseAnalysisToolPlatformAdapter(null, true);
        assertDoesNotThrow(() -> tools.record(null, null, null));
    }
}
