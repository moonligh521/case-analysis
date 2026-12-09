package com.moonligh.caseanalysis.service.caseanalysis.goldset;

import java.util.List;

/**
 * Execution-only Gold input. Expected annotations are deliberately absent so production execution
 * cannot leak labels into actual output.
 */
public record GoldCaseInput(
        String caseId,
        String domain,
        List<String> scenarioCodes,
        CaseAnalysisGoldCase.Input input,
        CaseAnalysisGoldCase.ExecutionFixture executionFixture) {

    public GoldCaseInput {
        scenarioCodes = scenarioCodes == null ? List.of() : List.copyOf(scenarioCodes);
        java.util.Objects.requireNonNull(input, "input");
        java.util.Objects.requireNonNull(executionFixture, "executionFixture");
    }
}
