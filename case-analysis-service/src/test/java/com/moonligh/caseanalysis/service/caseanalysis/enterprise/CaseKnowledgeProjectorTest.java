package com.moonligh.caseanalysis.service.caseanalysis.enterprise;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.moonligh.caseanalysis.domain.caseanalysis.enums.AdmissionStatus;
import com.moonligh.caseanalysis.domain.caseanalysis.enterprise.KnowledgeStatus;
import com.moonligh.caseanalysis.domain.caseanalysis.model.CaseFact;
import com.moonligh.caseanalysis.domain.caseanalysis.model.CaseFactEvidenceRef;
import com.moonligh.caseanalysis.domain.caseanalysis.model.CaseOrganizeSnapshot;
import com.moonligh.caseanalysis.domain.caseanalysis.model.ContractPaymentPhase;
import com.moonligh.caseanalysis.domain.caseanalysis.model.P03AdmissionDecision;
import java.util.List;
import org.junit.jupiter.api.Test;

class CaseKnowledgeProjectorTest {

    private final CaseKnowledgeProjector projector = new CaseKnowledgeProjector(new FactCompletenessProfiler());

    @Test
    void createsAuditableContractFactPackAndDoesNotUpgradeUserAssertion() {
        CaseOrganizeSnapshot organize = new CaseOrganizeSnapshot();
        organize.setCauseOfAction("买卖合同纠纷");
        organize.setPlaintiffs(List.of("甲公司"));
        organize.setFacts(List.of("[材料:采购合同.pdf · p.3] 合同总价100万元，已到货验收。", "[用户陈述] 对方已违约。"));
        organize.setPaymentPhases(List.of(phase("3.1", "30%", "签约且开票后7日", "CONFIRMED"),
                phase("3.2", "30%", "到货初验后7日", "CONFIRMED")));

        var graph = projector.project("case-1", null, organize);

        assertEquals("CONTRACT_V1", graph.getCompleteness().getProfileCode());
        // 合同金额、到货验收、违约主张已被材料/用户事实覆盖；付款计划尚不完整，因此只能是部分具备。
        assertEquals("PARTIAL", graph.getCompleteness().getOverallStatus());
        assertEquals(2, graph.getFacts().stream().filter(f -> "CONTRACT_PAYMENT_PHASE".equals(f.getType())).count());
        assertTrue(graph.getFacts().stream().anyMatch(f -> "CASE_FACT".equals(f.getType())
                && "USER_ASSERTION".equals(f.getSourceType())
                && KnowledgeStatus.CLAIMED == f.getStatus()));
        assertTrue(graph.getFacts().stream().anyMatch(f -> "CASE_FACT".equals(f.getType())
                && "MATERIAL".equals(f.getSourceType())
                && KnowledgeStatus.PENDING_VERIFY == f.getStatus()
                && "采购合同.pdf:p.3".equals(f.getSourceLocator())));
        assertFalse(graph.getFacts().stream().anyMatch(f -> "CASE_FACT".equals(f.getType())
                && "MATERIAL".equals(f.getSourceType())
                && KnowledgeStatus.CONFIRMED == f.getStatus()));
    }

    @Test
    void appliesTortProfileWithoutContractRequirements() {
        CaseOrganizeSnapshot organize = new CaseOrganizeSnapshot();
        organize.setCauseOfAction("机动车交通事故责任纠纷");
        organize.setFacts(List.of("[材料:事故认定书] 发生碰撞，造成医疗损失。"));

        var graph = projector.project("case-2", null, organize);

        assertEquals("TORT_V2", graph.getCompleteness().getProfileCode());
        assertTrue(graph.getCompleteness().getItems().stream().noneMatch(i -> "PAYMENT_PLAN".equals(i.getKey())));
        assertTrue(graph.isHumanConfirmationRequired());
    }

    @Test
    void refreshAdmissionMetaMarksHumanConfirmationWhenBlocked() {
        CaseOrganizeSnapshot organize = new CaseOrganizeSnapshot();
        organize.setCauseOfAction("买卖合同纠纷");
        organize.setFacts(List.of("[材料:采购合同.pdf] 合同价款"));
        organize.setAdmissionDecision(P03AdmissionDecision.builder()
                .status(AdmissionStatus.BLOCKED_PARTY)
                .canRunFullPipeline(false)
                .canRunDiagnosticPipeline(true)
                .pipelineMode("EVIDENCE_DIAGNOSTIC")
                .build());
        organize.setCanRunDownstream(false);

        var graph = projector.project("case-3", null, organize);
        projector.refreshAdmissionMeta(graph, null, organize);

        assertTrue(graph.isHumanConfirmationRequired());
        assertTrue(graph.getRevision() != null && graph.getRevision() > 0);
    }

    @Test
    void structuredCaseFactsCarryEvidenceRefsAndNeverAutoConfirm() {
        CaseOrganizeSnapshot organize = new CaseOrganizeSnapshot();
        organize.setCauseOfAction("买卖合同纠纷");
        organize.setFacts(List.of("[材料:采购合同.pdf · p.3] 合同总价100万元"));

        var graph = projector.project("case-4", null, organize);

        assertFalse(organize.getCaseFacts().isEmpty());
        assertTrue(graph.getFacts().stream().anyMatch(f -> "CASE_FACT".equals(f.getType())
                && f.getCaseFactId() != null
                && f.getEvidenceRefs() != null
                && !f.getEvidenceRefs().isEmpty()
                && f.getEvidenceRefs().get(0).getFileName().contains("采购合同")
                && KnowledgeStatus.PENDING_VERIFY == f.getStatus()));
        assertFalse(graph.getFacts().stream().anyMatch(f -> "CASE_FACT".equals(f.getType())
                && KnowledgeStatus.CONFIRMED == f.getStatus()));
    }

    @Test
    void verifiedDirectProofCanConfirm() {
        CaseOrganizeSnapshot organize = new CaseOrganizeSnapshot();
        organize.setCauseOfAction("买卖合同纠纷");
        CaseFact cf = new CaseFact();
        cf.setCaseFactId("CF-PROVEN");
        cf.setProposition("合同已签订");
        cf.setSourceType("MATERIAL");
        cf.setStatus("PENDING_VERIFY");
        cf.setSourceLocator("采购合同.pdf:p.1");
        CaseFactEvidenceRef ref = new CaseFactEvidenceRef();
        ref.setEvidenceId("ER1");
        ref.setFileName("采购合同.pdf");
        ref.setPageNo(1);
        ref.setRelation("DIRECT_PROOF");
        ref.setValidationStatus("VERIFIED");
        cf.getEvidenceRefs().add(ref);
        organize.setCaseFacts(List.of(cf));
        organize.setFacts(List.of("[材料:采购合同.pdf · p.1] 合同已签订"));

        var graph = projector.project("case-5", null, organize);

        assertTrue(graph.getFacts().stream().anyMatch(f -> "CASE_FACT".equals(f.getType())
                && "CF-PROVEN".equals(f.getCaseFactId())
                && KnowledgeStatus.CONFIRMED == f.getStatus()));
    }

    @Test
    void materialSupportedAndConflictKeepFivePhrases() {
        CaseOrganizeSnapshot organize = new CaseOrganizeSnapshot();
        organize.setCauseOfAction("买卖合同纠纷");
        CaseFact supported = new CaseFact();
        supported.setCaseFactId("CF-MS");
        supported.setProposition("合同总价128万");
        supported.setSourceType("MATERIAL");
        supported.setStatus("MATERIAL_SUPPORTED");
        supported.setSourceLocator("采购合同.pdf:p.1");
        CaseFact conflict = new CaseFact();
        conflict.setCaseFactId("CF-CF");
        conflict.setProposition("甲方名称冲突");
        conflict.setSourceType("MATERIAL");
        conflict.setStatus("CONFLICTING");
        conflict.setSourceLocator("验收单.pdf:p.2");
        organize.setCaseFacts(List.of(supported, conflict));

        var graph = projector.project("case-6", null, organize);
        assertTrue(graph.getFacts().stream().anyMatch(f ->
                "CF-MS".equals(f.getCaseFactId()) && f.getStatus() == KnowledgeStatus.MATERIAL_SUPPORTED));
        assertTrue(graph.getFacts().stream().anyMatch(f ->
                "CF-CF".equals(f.getCaseFactId()) && f.getStatus() == KnowledgeStatus.CONFLICTED));
        assertFalse(graph.getFacts().stream().anyMatch(f ->
                "CF-MS".equals(f.getCaseFactId()) && f.getStatus() == KnowledgeStatus.CONFIRMED));
    }

    private static ContractPaymentPhase phase(String no, String ratio, String conditions, String status) {
        ContractPaymentPhase phase = new ContractPaymentPhase();
        phase.setPhase(no); phase.setRatio(ratio); phase.setConditions(conditions); phase.setStatus(status);
        return phase;
    }
}
