package com.moonligh.caseanalysis.service.p01p02;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.moonligh.caseanalysis.infra.docparse.LegalFieldType;
import com.moonligh.caseanalysis.infra.docparse.PageRecognizeStatus;
import com.moonligh.caseanalysis.infra.docparse.RecognizedPage;
import java.util.List;
import org.junit.jupiter.api.Test;

/** 第四期：模糊合同、无付款凭证、主体冲突、重复确认。 */
class P01P02Phase4RegressionTest {

    private final MaterialFieldCandidateExtractor extractor = new MaterialFieldCandidateExtractor();
    private final MaterialPageQualityEvaluator evaluator = new MaterialPageQualityEvaluator();

    @Test
    void blurryContractKeepsPendingAndContinues() {
        RecognizedPage page = page(1, 0.31, "甲方：酒泉某商贸有限公司 合同总价人民币1,280,000元");
        MaterialConfirmationService confirm = new MaterialConfirmationService();
        confirm.replacePageQualities("att-blur", evaluator.evaluate("att-blur", List.of(page)));
        confirm.replaceCandidates("att-blur", extractor.extract("c", "att-blur", "模糊合同.pdf", List.of(page)));
        var snap = confirm.confirmFile("att-blur", "v1", FileRelevance.RELATED, "lawyer", page.getMergedText());
        assertTrue(snap.canContinue());
        assertEquals("READY_WITH_RISK", snap.analysisReadiness());
        assertTrue(snap.candidates().stream().anyMatch(c ->
                c.getCandidateStatus() == FieldCandidateStatus.FIELD_CONFIRMED
                        && c.getNormalizedValue() != null
                        && !c.getNormalizedValue().isBlank()));
        assertFalse(confirm.confirmMaterialFacts("att-blur", "v1",
                snap.candidates().stream().map(MaterialFieldCandidate::getCandidateId).toList(), "lawyer").isEmpty());
    }

    @Test
    void missingPaymentProofDoesNotBlock() {
        RecognizedPage page = page(1, 0.9, "甲方：甲公司 合同编号 QM-1 合同总价人民币100000元");
        List<MaterialFieldCandidate> fields = extractor.extract("c", "att-pay", "采购合同.pdf", List.of(page));
        assertTrue(fields.stream().noneMatch(f -> f.getFieldType() == LegalFieldType.PAYMENT_FLOW
                && f.getAbsenceReason() == null
                && f.getNormalizedValue() != null && !f.getNormalizedValue().isBlank()
                && f.getCandidateStatus() == FieldCandidateStatus.CANDIDATE
                && f.getNormalizedValue().matches("\\d{8,}")));
        MaterialConfirmationService confirm = new MaterialConfirmationService();
        confirm.replaceCandidates("att-pay", fields);
        var snap = confirm.confirmFile("att-pay", "v1", FileRelevance.RELATED, "lawyer", page.getMergedText());
        assertTrue(snap.canContinue());
    }

    @Test
    void partyConflictKeepsBothCandidates() {
        RecognizedPage page = page(1, 0.88,
                "甲方：合肥青梅科技有限公司 乙方：酒泉某商贸有限公司 另载甲方：合肥青梅科技公司");
        List<MaterialFieldCandidate> fields = extractor.extract("c", "att-party", "合同.pdf", List.of(page));
        long parties = fields.stream().filter(f -> f.getFieldType() == LegalFieldType.PARTY_NAME).count();
        assertTrue(parties >= 2, "主体冲突必须全部保留");
    }

    @Test
    void duplicateConfirmIsIdempotent() {
        MaterialConfirmationService confirm = new MaterialConfirmationService();
        MaterialFieldCandidate amount = new MaterialFieldCandidate();
        amount.setCandidateId("c-dup");
        amount.setFieldType(LegalFieldType.AMOUNT);
        amount.setRawValue("100");
        amount.setNormalizedValue("100");
        amount.setReviewPriority("P0");
        amount.setCandidateStatus(FieldCandidateStatus.CANDIDATE);
        confirm.replaceCandidates("att-dup", List.of(amount));
        confirm.confirmFile("att-dup", "v1", FileRelevance.RELATED, "lawyer", "稿");
        confirm.confirmFile("att-dup", "v1", FileRelevance.RELATED, "lawyer", "稿");
        confirm.decideField("att-dup", "v1", "c-dup", FieldConfirmAction.CONFIRM, null, null, "lawyer");
        confirm.decideField("att-dup", "v1", "c-dup", FieldConfirmAction.CONFIRM, null, null, "lawyer");
        assertEquals(1, confirm.audits("att-dup").stream().filter(a -> "FILE_CONFIRM".equals(a.action())).count());
        assertEquals(1, confirm.audits("att-dup").stream().filter(a -> "c-dup".equals(a.candidateId())).count());
        List<SupportedMaterialFact> first = confirm.confirmMaterialFacts("att-dup", "v1", List.of("c-dup"), "lawyer");
        List<SupportedMaterialFact> second = confirm.confirmMaterialFacts("att-dup", "v1", List.of("c-dup"), "lawyer");
        assertEquals(1, first.size());
        assertEquals(1, second.size());
        assertEquals("MATERIAL_SUPPORTED", first.get(0).status());
    }

    private static RecognizedPage page(int no, double confidence, String text) {
        return RecognizedPage.builder()
                .pageNo(no)
                .status(PageRecognizeStatus.SUCCESS)
                .mergedText(text)
                .ocrConfidence(confidence)
                .build();
    }
}
