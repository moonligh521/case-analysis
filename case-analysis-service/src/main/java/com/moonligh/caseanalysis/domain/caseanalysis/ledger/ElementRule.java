package com.moonligh.caseanalysis.domain.caseanalysis.ledger;

import java.util.List;

/** Deterministic element matching rule loaded from a versioned rule pack. */
public record ElementRule(
        String domain,
        String scenarioCode,
        String elementCode,
        String name,
        String importance,
        List<String> supportKeywords,
        List<String> semanticTypes,
        String missingQuestion,
        String matchMode) {

    public ElementRule(
            String domain,
            String scenarioCode,
            String elementCode,
            String name,
            String importance,
            List<String> supportKeywords,
            List<String> semanticTypes,
            String missingQuestion) {
        this(domain, scenarioCode, elementCode, name, importance, supportKeywords, semanticTypes,
                missingQuestion, "OCCURRENCE");
    }

    public ElementRule {
        supportKeywords = supportKeywords == null ? List.of() : List.copyOf(supportKeywords);
        semanticTypes = semanticTypes == null ? List.of() : List.copyOf(semanticTypes);
        matchMode = matchMode == null || matchMode.isBlank() ? "OCCURRENCE" : matchMode;
    }
}
