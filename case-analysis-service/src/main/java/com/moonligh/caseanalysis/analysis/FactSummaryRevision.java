package com.moonligh.caseanalysis.analysis;

import java.util.List;
import java.util.Optional;

/** 一次 P02 事实总结版本。独立于 P01 OCR revision。 */
public record FactSummaryRevision(
        String sessionId,
        String revision,
        String parentRevision,
        String status,
        List<String> inputOcrRevisions,
        List<ConfirmedFact> facts) {

    public static final String CURRENT = "CURRENT";
    public static final String STALE = "STALE";

    public FactSummaryRevision {
        inputOcrRevisions = inputOcrRevisions == null ? List.of() : List.copyOf(inputOcrRevisions);
        facts = facts == null ? List.of() : List.copyOf(facts);
    }

    public Optional<FactSourceAnchor> locate(String sourceId) {
        if (sourceId == null || sourceId.isBlank()) {
            return Optional.empty();
        }
        for (ConfirmedFact fact : facts) {
            for (FactSourceAnchor source : fact.sources()) {
                if (sourceId.equals(source.sourceId())) {
                    return Optional.of(source);
                }
            }
        }
        return Optional.empty();
    }
}
