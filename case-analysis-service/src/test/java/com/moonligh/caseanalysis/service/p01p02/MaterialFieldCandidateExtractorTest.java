package com.moonligh.caseanalysis.service.p01p02;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.moonligh.caseanalysis.infra.docparse.LegalFieldType;
import com.moonligh.caseanalysis.infra.docparse.PageRecognizeStatus;
import com.moonligh.caseanalysis.infra.docparse.RecognizedPage;
import java.util.List;
import org.junit.jupiter.api.Test;

class MaterialFieldCandidateExtractorTest {

    private final MaterialFieldCandidateExtractor extractor = new MaterialFieldCandidateExtractor();

    @Test
    void extractsPartyAmountContractWithLocatorAndDoesNotOverwriteConflicts() {
        RecognizedPage page = RecognizedPage.builder()
                .pageNo(1)
                .status(PageRecognizeStatus.SUCCESS)
                .mergedText("甲方：合肥青梅科技有限公司 统一社会信用代码 91340100MA2XXXXX1X "
                        + "合同编号：QM-2024-001 签订日期：2024年3月1日 合同总价人民币1,280,000元 "
                        + "另载合同总价人民币1,300,000元")
                .ocrConfidence(0.88)
                .build();

        List<MaterialFieldCandidate> candidates = extractor.extract("case-1", "att-1", "采购合同.pdf", List.of(page));

        assertTrue(candidates.stream().anyMatch(c -> c.getFieldType() == LegalFieldType.PARTY_NAME
                && c.getRawValue().contains("合肥青梅")
                && c.getPageNo() == 1
                && c.getQuote() != null
                && c.getFileName().equals("采购合同.pdf")));
        assertTrue(candidates.stream().anyMatch(c -> c.getFieldType() == LegalFieldType.CONTRACT_NUMBER
                && c.getNormalizedValue().contains("QM-2024-001")));
        long amounts = candidates.stream().filter(c -> c.getFieldType() == LegalFieldType.AMOUNT).count();
        assertTrue(amounts >= 2, "同字段多候选必须全部保留");
        assertTrue(candidates.stream().allMatch(c -> c.getCandidateStatus() == FieldCandidateStatus.CANDIDATE));
        assertTrue(candidates.stream().allMatch(c -> c.getConfidence() != null && c.getConfidence() > 0));
    }

    @Test
    void distinguishesUnreadPageFromFieldNotWritten() {
        RecognizedPage blank = RecognizedPage.builder()
                .pageNo(2)
                .status(PageRecognizeStatus.UNREADABLE)
                .mergedText("")
                .ocrConfidence(0.05)
                .build();
        RecognizedPage readableNoAmount = RecognizedPage.builder()
                .pageNo(1)
                .status(PageRecognizeStatus.SUCCESS)
                .mergedText("本合同仅约定保密义务，不含价款条款。")
                .ocrConfidence(0.9)
                .build();

        List<MaterialFieldCandidate> candidates = extractor.extract(
                "case-1", "att-1", "保密协议.pdf", List.of(readableNoAmount, blank));

        assertTrue(candidates.stream().anyMatch(c ->
                c.getFieldType() == LegalFieldType.AMOUNT
                        && c.getAbsenceReason() == FieldAbsenceReason.NOT_WRITTEN));
        assertTrue(candidates.stream().anyMatch(c ->
                c.getPageNo() == 2
                        && c.getAbsenceReason() == FieldAbsenceReason.NOT_READ));
        assertFalse(candidates.stream().anyMatch(c ->
                c.getAbsenceReason() == FieldAbsenceReason.NOT_WRITTEN
                        && c.getAbsenceReason() == FieldAbsenceReason.NOT_READ));
    }

    @Test
    void ranksUserCorrectedAboveConfirmedAboveHighConfidenceOcr() {
        MaterialFieldCandidate low = candidate("a", 0.4, FieldCandidateStatus.CANDIDATE);
        MaterialFieldCandidate high = candidate("b", 0.91, FieldCandidateStatus.CANDIDATE);
        MaterialFieldCandidate confirmed = candidate("c", 0.5, FieldCandidateStatus.FIELD_CONFIRMED);
        MaterialFieldCandidate corrected = candidate("d", 0.3, FieldCandidateStatus.USER_CORRECTED);

        List<MaterialFieldCandidate> ranked = MaterialFieldCandidateRanker.rank(
                List.of(low, high, confirmed, corrected));

        assertEquals("d", ranked.get(0).getCandidateId());
        assertEquals("c", ranked.get(1).getCandidateId());
        assertEquals("b", ranked.get(2).getCandidateId());
        assertEquals("a", ranked.get(3).getCandidateId());
    }

    private static MaterialFieldCandidate candidate(String id, double confidence, FieldCandidateStatus status) {
        MaterialFieldCandidate c = new MaterialFieldCandidate();
        c.setCandidateId(id);
        c.setFieldType(LegalFieldType.AMOUNT);
        c.setRawValue("x");
        c.setNormalizedValue("x");
        c.setConfidence(confidence);
        c.setCandidateStatus(status);
        return c;
    }
}
