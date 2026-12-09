package com.moonligh.caseanalysis.service.caseanalysis.goldset;

import java.util.ArrayList;
import java.util.List;

/** Frozen MVP thresholds. Business sample sufficiency is deliberately separate. */
public final class GoldThresholdPolicy {

    public GoldSetReport evaluate(GoldMetrics metrics, int validCaseCount) {
        if (metrics == null || !metrics.denominatorsComplete()) {
            throw new IllegalArgumentException("Gold metric denominator is ambiguous");
        }
        List<String> failures = new ArrayList<>();
        if (!metrics.notApplicableDimensions().contains("P01_OCR_PAGE_QUALITY")) {
            below(failures, "P01_OCR_PAGE_QUALITY", metrics.p01AnchorCoverage(), .95);
        }
        below(failures, "P02_RECALL", metrics.p02Recall(), .90);
        below(failures, "P03_FACT_RECALL", metrics.p03FactRecall(), .90);
        below(failures, "P03_PROPOSITION_TOPOLOGY_RECALL", metrics.p03PropositionRecall(), .90);
        below(failures, "P03_ELEMENT_RECALL", metrics.p03ElementRecall(), .90);
        if (metrics.partyPollutionCount() != 0) failures.add("P03_PARTY_POLLUTION");
        below(failures, "P04_ISSUE_RECALL", metrics.p04IssueRecall(), .90);
        if (metrics.p04FalseActivationRate() > .05) failures.add("P04_FALSE_ACTIVATION");
        below(failures, "P04_RESEARCH_QUESTION_TOPOLOGY_RECALL", metrics.p04ResearchQuestionRecall(), .90);
        below(failures, "AUTHORITY_TOPOLOGY_RECALL", metrics.authorityRecall(), .90);
        below(failures, "P05_CONCLUSION_TOPOLOGY_RECALL", metrics.p05ConclusionRecall(), .90);
        if (metrics.unsupportedCertainConclusionCount() != 0) {
            failures.add("P05_P07_P08_UNSUPPORTED_CERTAIN_CONCLUSION");
        }
        below(failures, "P09_CRITICAL_EVIDENCE_GAP_RECALL", metrics.p09CriticalEvidenceGapRecall(), .90);
        below(failures, "P11_BLOCKER_RECALL", metrics.p11BlockerRecall(), 1.0);
        if (metrics.unexpectedP11BlockerCount() != 0) {
            failures.add("P11_UNEXPECTED_BLOCKER");
        }
        boolean passed = failures.isEmpty();
        boolean businessEligible = passed && validCaseCount >= 40;
        String code = !passed
                ? "ENGINEERING_THRESHOLDS_NOT_MET"
                : businessEligible ? "BUSINESS_RELEASE_ELIGIBLE" : "BUSINESS_RELEASE_NOT_MET";
        return new GoldSetReport(
                "1.0", passed, businessEligible, code, validCaseCount, metrics, List.copyOf(failures));
    }

    private static void below(List<String> failures, String name, double actual, double threshold) {
        if (!Double.isFinite(actual) || actual < threshold) failures.add(name);
    }
}
