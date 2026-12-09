package com.moonligh.caseanalysis.service.p01p02;

import java.util.List;

public record MaterialConfirmationSnapshot(
        String attachmentId,
        String materialVersion,
        FileConfirmStatus fileStatus,
        boolean excludedFromAnalysis,
        boolean canContinue,
        String analysisReadiness,
        int pendingCriticalFields,
        boolean factsProven,
        List<MaterialFieldCandidate> candidates,
        List<MaterialPageQuality> pageQualities,
        String riskSummary) {

    public MaterialConfirmationSnapshot {
        canContinue = true;
        factsProven = false;
        candidates = candidates == null ? List.of() : List.copyOf(candidates);
        pageQualities = pageQualities == null ? List.of() : List.copyOf(pageQualities);
    }
}
