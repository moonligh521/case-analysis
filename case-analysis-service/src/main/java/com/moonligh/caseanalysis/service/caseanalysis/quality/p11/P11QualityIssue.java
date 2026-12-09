package com.moonligh.caseanalysis.service.caseanalysis.quality.p11;

import java.util.List;

public record P11QualityIssue(
        String code,
        P11IssueSeverity severity,
        List<String> relatedIds,
        String message,
        String repairStep) {

    public P11QualityIssue {
        relatedIds = relatedIds == null ? List.of() : List.copyOf(relatedIds);
    }
}
