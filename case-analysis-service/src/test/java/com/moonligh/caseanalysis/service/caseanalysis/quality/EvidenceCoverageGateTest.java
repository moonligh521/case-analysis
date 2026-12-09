package com.moonligh.caseanalysis.service.caseanalysis.quality;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.moonligh.caseanalysis.domain.caseanalysis.model.CaseAnalysisResults;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

class EvidenceCoverageGateTest {

    private final EvidenceCoverageGate gate = new EvidenceCoverageGate();

    @Test
    void failsWhenConfirmedAttachmentMissingFromEvidence() {
        List<ResultInputSnapshot.AttachmentSlice> attachments = List.of(
                new ResultInputSnapshot.AttachmentSlice("att-1", "采购合同.pdf", "已具备证据", "合同"),
                new ResultInputSnapshot.AttachmentSlice("att-2", "验收单.pdf", "已具备证据", "验收"));

        CaseAnalysisResults.EvidenceBlock evidence = new CaseAnalysisResults.EvidenceBlock();
        evidence.setExisting(List.of(Map.of("name", "采购合同.pdf", "purpose", "证明合同成立")));
        evidence.setToCollect(List.of());

        EvidenceCoverageGate.CoverageVerdict verdict = gate.evaluate(attachments, evidence, List.of());
        assertFalse(verdict.passed());
        assertTrue(verdict.failures().stream().anyMatch(f -> f.contains("验收单.pdf")));
    }

    @Test
    void failsWhenPendingVerifyLacksAction() {
        List<ResultInputSnapshot.AttachmentSlice> attachments = List.of(
                new ResultInputSnapshot.AttachmentSlice(
                        "att-3", "酒泉验收单.pdf", "待核验", "辅助验收待核验"));

        CaseAnalysisResults.EvidenceBlock evidence = new CaseAnalysisResults.EvidenceBlock();
        evidence.setExisting(List.of());
        evidence.setToCollect(List.of());

        EvidenceCoverageGate.CoverageVerdict verdict = gate.evaluate(attachments, evidence, List.of());
        assertFalse(verdict.passed());
        assertTrue(verdict.failures().stream().anyMatch(f -> f.contains("MISSING_PENDING_VERIFY_ACTION")));
    }

    @Test
    void failsWhenP03PendingMissingSupplementMapping() {
        CaseAnalysisResults.EvidenceBlock evidence = new CaseAnalysisResults.EvidenceBlock();
        evidence.setExisting(List.of(Map.of("name", "采购合同.pdf")));
        evidence.setToCollect(List.of(Map.of("name", "无关材料", "purpose", "说明")));

        EvidenceCoverageGate.CoverageVerdict verdict = gate.evaluate(
                List.of(new ResultInputSnapshot.AttachmentSlice("att-1", "采购合同.pdf", "已具备证据", "合同")),
                evidence,
                List.of("CONTRACT:PAYMENT_RECEIPT"));
        assertFalse(verdict.passed());
        assertTrue(verdict.failures().stream()
                .anyMatch(f -> f.contains("MISSING_PENDING_CHECK_SUPPLEMENT")));
    }

    @Test
    void passesWhenCoverageComplete() {
        List<ResultInputSnapshot.AttachmentSlice> attachments = List.of(
                new ResultInputSnapshot.AttachmentSlice("att-1", "采购合同.pdf", "已具备证据", "合同"),
                new ResultInputSnapshot.AttachmentSlice(
                        "att-2", "酒泉验收单.pdf", "PENDING_VERIFY", "待核验"));

        CaseAnalysisResults.EvidenceBlock evidence = new CaseAnalysisResults.EvidenceBlock();
        evidence.setExisting(List.of(Map.of("name", "采购合同.pdf", "purpose", "合同")));
        evidence.setToCollect(List.of(
                Map.of("name", "酒泉验收单核验说明", "purpose", "待核验酒泉验收单与项目关系"),
                Map.of("name", "付款凭证", "purpose", "补证 CONTRACT:PAYMENT_RECEIPT")));

        EvidenceCoverageGate.CoverageVerdict verdict = gate.evaluate(
                attachments, evidence, List.of("CONTRACT:PAYMENT_RECEIPT"));
        assertTrue(verdict.passed(), () -> String.join("; ", verdict.failures()));
    }
}
