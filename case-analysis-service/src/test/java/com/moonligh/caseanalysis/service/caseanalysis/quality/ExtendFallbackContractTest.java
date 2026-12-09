package com.moonligh.caseanalysis.service.caseanalysis.quality;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.moonligh.caseanalysis.domain.caseanalysis.model.CaseAnalysisResults;
import com.moonligh.caseanalysis.domain.caseanalysis.model.CaseOrganizeSnapshot;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

class ExtendFallbackContractTest {
    @Test
    void headingsOnlyAreShellAndFallbackCreatesAnswers() {
        CaseAnalysisResults results = new CaseAnalysisResults();
        results.getExtend().setItems(List.of(Map.of("question", "付款是否到期？")));
        assertTrue(ExtendFallback.isExtendShell(results.getExtend()));

        boolean applied = new ExtendFallback().applyIfShell(results, new CaseOrganizeSnapshot(), List.of());

        assertTrue(applied);
        assertFalse(ExtendFallback.isExtendShell(results.getExtend()));
        assertTrue(results.getExtend().getItems().stream().allMatch(i -> String.valueOf(i.get("answer")).length() >= 40));
    }
}
