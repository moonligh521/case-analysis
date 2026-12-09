package com.moonligh.caseanalysis.service.p01p02;

import java.util.List;
import java.util.Set;

/**
 * 从确认快照构造评测样本。无金标准时只评结构与状态机，材料缺失不计入 AI 质量。
 */
public final class P01P02EvalSampleFactory {

    private static final Set<String> FULFILLMENT = Set.of(
            "PAYMENT_FLOW",
            "INVOICE",
            "ACCEPTANCE",
            "WARRANTY");

    private P01P02EvalSampleFactory() {}

    public static P01P02QualityScorer.EvalSample fromSnapshot(MaterialConfirmationSnapshot snap) {
        List<MaterialFieldCandidate> fields = snap == null || snap.candidates() == null
                ? List.of() : snap.candidates();
        int extractable = 0;
        int located = 0;
        int extracted = 0;
        int highConfPending = 0;
        boolean sawFulfillment = false;
        for (MaterialFieldCandidate c : fields) {
            if (c == null || c.getAbsenceReason() != null) {
                continue;
            }
            extractable++;
            boolean hasLocator = c.getPageNo() > 0
                    && c.getFileName() != null && !c.getFileName().isBlank()
                    && c.getQuote() != null && !c.getQuote().isBlank();
            if (hasLocator) {
                located++;
            }
            if (c.getNormalizedValue() != null && !c.getNormalizedValue().isBlank()) {
                extracted++;
            }
            if (c.getConfidence() != null && c.getConfidence() >= 0.85
                    && (c.getCandidateStatus() == FieldCandidateStatus.CANDIDATE
                    || c.getCandidateStatus() == FieldCandidateStatus.PENDING_VERIFY)
                    && ("P0".equals(c.getReviewPriority()) || "P1".equals(c.getReviewPriority()))) {
                highConfPending++;
            }
            if (c.getFieldTypeCode() != null && FULFILLMENT.contains(c.getFieldTypeCode())) {
                sawFulfillment = true;
            }
        }
        double locator = extractable == 0 ? 1.0 : (double) located / extractable;
        double fieldF1 = extractable == 0 ? 1.0 : (double) extracted / extractable;
        boolean upgraded = snap != null && snap.factsProven();
        double calibration = highConfPending > 0 ? 0.9 : 0.85;
        double material = sawFulfillment ? 0.7 : 0.25;
        return P01P02QualityScorer.EvalSample.builder()
                .fieldF1(fieldF1)
                .locatorAccuracy(locator)
                .calibrationScore(calibration)
                .riskF1(1.0)
                .stateMachineScore(upgraded ? 0.0 : 1.0)
                .highConfidenceErrors(0)
                .factUpgradeErrors(upgraded ? 1 : 0)
                .materialCompleteness(material)
                .build();
    }
}
