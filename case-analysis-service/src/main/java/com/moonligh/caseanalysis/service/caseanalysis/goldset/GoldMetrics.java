package com.moonligh.caseanalysis.service.caseanalysis.goldset;

import java.util.List;

public record GoldMetrics(
        double p01AnchorCoverage,
        double p02Recall,
        double p03FactRecall,
        double p03PropositionRecall,
        double p03ElementRecall,
        int partyPollutionCount,
        double p04IssueRecall,
        double p04FalseActivationRate,
        double p04ResearchQuestionRecall,
        double authorityRecall,
        double p05ConclusionRecall,
        int unsupportedCertainConclusionCount,
        double p09CriticalEvidenceGapRecall,
        double p11BlockerRecall,
        int unexpectedP11BlockerCount,
        int p11WarningCount,
        boolean denominatorsComplete,
        List<String> notApplicableDimensions) {

    public GoldMetrics {
        notApplicableDimensions = notApplicableDimensions == null ? List.of() : List.copyOf(notApplicableDimensions);
    }

    public GoldMetrics(
            double p01AnchorCoverage,
            double p02Recall,
            double p03FactRecall,
            double p03PropositionRecall,
            double p03ElementRecall,
            int partyPollutionCount,
            double p04IssueRecall,
            double p04FalseActivationRate,
            double p04ResearchQuestionRecall,
            double authorityRecall,
            double p05ConclusionRecall,
            int unsupportedCertainConclusionCount,
            double p09CriticalEvidenceGapRecall,
            double p11BlockerRecall,
            boolean denominatorsComplete,
            List<String> notApplicableDimensions) {
        this(p01AnchorCoverage, p02Recall, p03FactRecall, p03PropositionRecall, p03ElementRecall,
                partyPollutionCount, p04IssueRecall, p04FalseActivationRate, p04ResearchQuestionRecall,
                authorityRecall, p05ConclusionRecall, unsupportedCertainConclusionCount,
                p09CriticalEvidenceGapRecall, p11BlockerRecall, 0, 0,
                denominatorsComplete, notApplicableDimensions);
    }

    public static GoldMetrics passing() {
        return new GoldMetrics(1, 1, 1, 1, 1, 0, 1, 0, 1, 1, 1, 0, 1, 1, 0, 0, true, List.of());
    }

    public GoldMetrics withP11BlockerRecall(double value) {
        return new GoldMetrics(
                p01AnchorCoverage, p02Recall, p03FactRecall, p03PropositionRecall, p03ElementRecall,
                partyPollutionCount, p04IssueRecall, p04FalseActivationRate, p04ResearchQuestionRecall,
                authorityRecall, p05ConclusionRecall, unsupportedCertainConclusionCount,
                p09CriticalEvidenceGapRecall, value, unexpectedP11BlockerCount, p11WarningCount,
                denominatorsComplete, notApplicableDimensions);
    }

    public GoldMetrics withDenominatorsComplete(boolean value) {
        return new GoldMetrics(
                p01AnchorCoverage, p02Recall, p03FactRecall, p03PropositionRecall, p03ElementRecall,
                partyPollutionCount, p04IssueRecall, p04FalseActivationRate, p04ResearchQuestionRecall,
                authorityRecall, p05ConclusionRecall, unsupportedCertainConclusionCount,
                p09CriticalEvidenceGapRecall, p11BlockerRecall, unexpectedP11BlockerCount, p11WarningCount,
                value, notApplicableDimensions);
    }

    public GoldMetrics withUnexpectedP11BlockerCount(int value) {
        return new GoldMetrics(
                p01AnchorCoverage, p02Recall, p03FactRecall, p03PropositionRecall, p03ElementRecall,
                partyPollutionCount, p04IssueRecall, p04FalseActivationRate, p04ResearchQuestionRecall,
                authorityRecall, p05ConclusionRecall, unsupportedCertainConclusionCount,
                p09CriticalEvidenceGapRecall, p11BlockerRecall, value, p11WarningCount,
                denominatorsComplete, notApplicableDimensions);
    }
}
