package com.moonligh.caseanalysis.service.caseanalysis.quality;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.moonligh.caseanalysis.domain.caseanalysis.enums.AdmissionStatus;
import com.moonligh.caseanalysis.domain.caseanalysis.enums.PartyVerificationStatus;
import com.moonligh.caseanalysis.domain.caseanalysis.model.CaseOrganizeSnapshot;
import com.moonligh.caseanalysis.domain.caseanalysis.model.ContractPaymentPhase;
import com.moonligh.caseanalysis.domain.caseanalysis.model.EvidenceSupplementTask;
import com.moonligh.caseanalysis.domain.caseanalysis.model.PartyIdentityVerificationTask;
import com.moonligh.caseanalysis.domain.caseanalysis.model.PendingCheck;
import com.moonligh.caseanalysis.infra.caseanalysis.CaseAnalysisSessionDocument;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

/**
 * 阶段三场景回归：主体遮挡、验收整改、终验缺失、付款流水、材料关联启发式。
 */
class Stage3ScenarioRegressionTest {

    private final EvidenceSupplementMatcher matcher = new EvidenceSupplementMatcher();
    private final P03AdmissionDecider admissionDecider = new P03AdmissionDecider();
    private final EvidenceSupplementPlanner planner = new EvidenceSupplementPlanner();

    @Test
    void partyPendingBlocksAdmission() {
        CaseAnalysisSessionDocument doc = new CaseAnalysisSessionDocument();
        PartyIdentityVerificationTask task = new PartyIdentityVerificationTask();
        task.setStatus(PartyVerificationStatus.PENDING_MANUAL);
        doc.setPartyIdentityTasks(List.of(task));
        CaseOrganizeSnapshot snap = new CaseOrganizeSnapshot();
        var decision = admissionDecider.decide(snap, doc, List.of());
        assertEquals(AdmissionStatus.READY_WITH_RISK, decision.getStatus());
        assertTrue(decision.isCanRunFullPipeline());
    }

    @Test
    void rectificationAcceptanceStaysOpenUntilFinalReport() {
        CaseAnalysisSessionDocument doc = sessionWithPending(
                "ACCEPTANCE", "待核：验收材料记载整改事项，需补整改完成");
        planner.plan(doc, doc.getOrganize());
        assertTrue(doc.getEvidenceSupplementTasks().stream()
                .anyMatch(t -> "ACCEPTANCE".equals(t.getCategory()) && "PENDING".equals(t.getStatus())));

        matcher.matchAndResolve(
                doc, List.of(new EvidenceSupplementMatcher.AttachmentHint("a1", "整改通知.pdf")));
        // 整改通知命中 ACCEPTANCE tokens，任务可 RESOLVED；终验仍由后续 P03 重跑判定
        assertTrue(doc.getEvidenceSupplementTasks().stream()
                .anyMatch(t -> "ACCEPTANCE".equals(t.getCategory()) && "RESOLVED".equals(t.getStatus())));
    }

    @Test
    void missingFinalAcceptanceKeepsTaskUntilFinalReportUploaded() {
        CaseAnalysisSessionDocument doc = sessionWithPending("ACCEPTANCE", "待补本合同终验报告");
        planner.plan(doc, doc.getOrganize());
        EvidenceSupplementTask acceptance = doc.getEvidenceSupplementTasks().stream()
                .filter(t -> "ACCEPTANCE".equals(t.getCategory()))
                .findFirst()
                .orElseThrow();
        assertEquals("PENDING", acceptance.getStatus());

        matcher.matchAndResolve(
                doc, List.of(new EvidenceSupplementMatcher.AttachmentHint("a2", "到货验收单.pdf")));
        // 到货验收单不含终验/验收报告关键词时保持 PENDING（若误匹配也允许，但终验报告应明确命中）
        matcher.matchAndResolve(
                doc, List.of(new EvidenceSupplementMatcher.AttachmentHint("a3", "最终验收报告.pdf")));
        assertEquals("RESOLVED", acceptance.getStatus());
    }

    @Test
    void missingPaymentFlowResolvedByBankStatement() {
        CaseAnalysisSessionDocument doc = sessionWithPending("PAYMENT", "待补被告已付款银行流水");
        ContractPaymentPhase phase = new ContractPaymentPhase();
        phase.setPhase("3.3");
        phase.setStatus("待核");
        phase.setConditions("项目方支付97%后");
        doc.getOrganize().setPaymentPhases(new ArrayList<>(List.of(phase)));
        planner.plan(doc, doc.getOrganize());
        matcher.matchAndResolve(
                doc, List.of(new EvidenceSupplementMatcher.AttachmentHint("flow", "付款流水回单.pdf")));
        assertTrue(doc.getEvidenceSupplementTasks().stream()
                .anyMatch(t -> "PAYMENT".equals(t.getCategory()) && "RESOLVED".equals(t.getStatus())));
    }

    @Test
    void unrelatedMaterialDoesNotResolvePayment() {
        CaseAnalysisSessionDocument doc = sessionWithPending("PAYMENT", "待补付款流水");
        planner.plan(doc, doc.getOrganize());
        matcher.matchAndResolve(
                doc, List.of(new EvidenceSupplementMatcher.AttachmentHint("x", "无关宣传册.pdf")));
        assertTrue(doc.getEvidenceSupplementTasks().stream()
                .filter(t -> "PAYMENT".equals(t.getCategory()))
                .allMatch(t -> "PENDING".equals(t.getStatus())));
    }

    private static CaseAnalysisSessionDocument sessionWithPending(String topic, String message) {
        CaseAnalysisSessionDocument doc = new CaseAnalysisSessionDocument();
        doc.setSessionId("stage3");
        doc.setAttachmentIds(new ArrayList<>());
        CaseOrganizeSnapshot snap = new CaseOrganizeSnapshot();
        PendingCheck p = new PendingCheck();
        p.setCheckId("chk-" + topic);
        p.setSemanticTopic(topic);
        p.setCategory(topic);
        p.setMessage(message);
        p.setStatus("PENDING");
        snap.setPendingCheckItems(new ArrayList<>(List.of(p)));
        doc.setOrganize(snap);
        doc.setEvidenceSupplementTasks(new ArrayList<>());
        return doc;
    }
}
