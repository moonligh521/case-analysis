package com.moonligh.caseanalysis.service.caseanalysis.quality;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.moonligh.caseanalysis.domain.caseanalysis.model.CaseOrganizeSnapshot;
import com.moonligh.caseanalysis.domain.caseanalysis.model.CaseSyncSnapshot;
import java.util.List;
import org.junit.jupiter.api.Test;

class ContractPaymentPlanReconcilerTest {

    @Test
    void backfillsPhasesFromContractDigestWhenModelOmitsThem() {
        CaseSyncSnapshot sync = new CaseSyncSnapshot();
        sync.setAttachmentDigest(List.of("【采购合同.pdf 第3页】3.1条：项目方支付30%且开具发票后7个工作日支付30%，金额435,840.90元；"
                + "3.2条：到货初验合格、开票后7日支付30%；3.3条：终验且项目方付款至97%后支付37%；"
                + "3.4条：质保期满无质量问题后支付3%。"));
        CaseOrganizeSnapshot organize = new CaseOrganizeSnapshot();

        assertTrue(ContractPaymentPlanReconciler.reconcile(sync, organize));
        assertEquals(4, organize.getPaymentPhases().size());
        assertEquals("3.1", organize.getPaymentPhases().get(0).getPhase());
        assertEquals("30%", organize.getPaymentPhases().get(0).getRatio());
        assertEquals("TO_VERIFY", organize.getPaymentPhases().get(0).getStatus());
    }

    @Test
    void backfillsPartialPhaseFromStructuredMaterialCard() {
        CaseSyncSnapshot sync = new CaseSyncSnapshot();
        sync.setAttachmentDigest(List.of("【采购合同.pdf】paymentTerms:[{\"phase\":\"3.1\",\"conditions\":\"合同签订后支付\"},"
                + "{\"phase\":\"3.2\",\"conditions\":\"到货验收后支付\"}]"));
        CaseOrganizeSnapshot organize = new CaseOrganizeSnapshot();

        assertTrue(ContractPaymentPlanReconciler.reconcile(sync, organize));
        assertEquals(2, organize.getPaymentPhases().size());
        assertEquals("PARTIAL", organize.getPaymentPhases().get(0).getStatus());
    }

    @Test
    void mergesEvidencePhasesWhenModelAlreadyReturnedOnlyFirstPhase() {
        CaseSyncSnapshot sync = new CaseSyncSnapshot();
        sync.setAttachmentDigest(List.of("【采购合同.pdf】3.1条：签约后支付30%；3.2条：初验后支付30%；"
                + "3.3条：终验后支付37%；3.4条：质保期满支付3%。"));
        CaseOrganizeSnapshot organize = new CaseOrganizeSnapshot();
        com.moonligh.caseanalysis.domain.caseanalysis.model.ContractPaymentPhase first =
                new com.moonligh.caseanalysis.domain.caseanalysis.model.ContractPaymentPhase();
        first.setPhase("3.1");
        first.setConditions("签约后支付");
        organize.setPaymentPhases(new java.util.ArrayList<>(List.of(first)));

        assertTrue(ContractPaymentPlanReconciler.reconcile(sync, organize));
        assertEquals(4, organize.getPaymentPhases().size());
        assertEquals("37%", organize.getPaymentPhases().get(2).getRatio());
    }

    @Test
    void usesUntruncatedFactPackBeforeDigest() {
        CaseSyncSnapshot sync = new CaseSyncSnapshot();
        sync.setAttachmentDigest(List.of("旧摘要仅有3.1条：支付30%。"));
        sync.setAttachmentFactPacks(List.of("""
                {"transaction":{"paymentTerms":[
                {"phase":"3.1","conditions":"签约后支付30%","sourcePages":[3]},
                {"phase":"3.2","conditions":"初验后支付30%","sourcePages":[3]},
                {"phase":"3.3","conditions":"终验后支付37%","sourcePages":[3]},
                {"phase":"3.4","conditions":"质保期满支付3%","sourcePages":[3]}]}}
                """));
        CaseOrganizeSnapshot organize = new CaseOrganizeSnapshot();

        ContractPaymentPlanReconciler.reconcile(sync, organize);

        assertEquals(4, organize.getPaymentPhases().size());
        assertEquals("CONFIRMED", organize.getPaymentPhases().get(3).getStatus());
        assertEquals("合同附件:p.3", organize.getPaymentPhases().get(3).getSource());
    }

    @Test
    void materialClauseNumbersAreAuthoritativeOverModelOrdinalNames() {
        CaseSyncSnapshot sync = new CaseSyncSnapshot();
        sync.setAttachmentFactPacks(List.of("""
                {"transaction":{"paymentTerms":[
                {"phase":"3.1","conditions":"签约后支付30%"},
                {"phase":"3.2","conditions":"初验后支付30%"},
                {"phase":"3.3","conditions":"终验后支付37%"},
                {"phase":"3.4","conditions":"质保期满支付3%"}]}}
                """));
        CaseOrganizeSnapshot organize = new CaseOrganizeSnapshot();
        var modelFirst = new com.moonligh.caseanalysis.domain.caseanalysis.model.ContractPaymentPhase();
        modelFirst.setPhase("第一期");
        modelFirst.setDueRule("开票后7个工作日");
        var modelFourth = new com.moonligh.caseanalysis.domain.caseanalysis.model.ContractPaymentPhase();
        modelFourth.setPhase("第4期");
        organize.setPaymentPhases(new java.util.ArrayList<>(List.of(modelFirst, modelFourth)));

        ContractPaymentPlanReconciler.reconcile(sync, organize);

        assertEquals(4, organize.getPaymentPhases().size());
        assertEquals("3.1", organize.getPaymentPhases().get(0).getPhase());
        assertEquals("开票后7个工作日", organize.getPaymentPhases().get(0).getDueRule());
        assertEquals("3.4", organize.getPaymentPhases().get(3).getPhase());
    }
}
