package com.moonligh.caseanalysis.service.caseanalysis.goldset;

import java.util.List;

public record GoldSetReport(
        String schemaVersion,
        boolean passed,
        boolean businessReleaseEligible,
        String releaseCode,
        int validCaseCount,
        GoldMetrics metrics,
        List<String> failures) {

    public static GoldSetReport evaluatorError(int caseCount, RuntimeException error) {
        String type = error == null ? "RuntimeException" : error.getClass().getSimpleName();
        return new GoldSetReport(
                "1.0", false, false, "EVALUATOR_ERROR", caseCount, null, List.of(type));
    }
}
