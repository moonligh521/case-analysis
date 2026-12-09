package com.moonligh.caseanalysis.service.caseanalysis.quality;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.moonligh.caseanalysis.domain.caseanalysis.model.CaseOrganizeSnapshot;
import com.moonligh.caseanalysis.domain.caseanalysis.model.CaseSyncSnapshot;
import com.moonligh.caseanalysis.domain.caseanalysis.model.ContractPaymentPhase;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

class PaymentPhaseLedgerTest {

    /** 结果10 回归：PAGE_FACTS 四个 PAYMENT 原子事实必须保留两期相同 30%。 */
    @Test
    void keepsFourPageFactsPhasesIncludingTwoIdenticalRatios() {
        CaseSyncSnapshot sync = pageFactsSync();
        List<ContractPaymentPhase> phases = PaymentPhaseLedger.from(sync).phases();

        assertEquals(4, phases.size());
        assertEquals("3.1", phases.get(0).getPhase());
        assertEquals("3.2", phases.get(1).getPhase());
        assertEquals("30%", phases.get(0).getRatio());
        assertEquals("30%", phases.get(1).getRatio());
        assertEquals("37%", phases.get(2).getRatio());
        assertEquals("3%", phases.get(3).getRatio());
        assertTrue(phases.get(0).getEvidenceFactIds().contains("fact-31"));
        assertTrue(phases.get(0).getEvidencePages().stream().anyMatch(p -> p.contains("采购合同.pdf")));
        phases.forEach(phase -> {
            assertTrue(phase.getConditions() != null && !phase.getConditions().isBlank());
            assertEquals("UNPROVEN", phase.getConditionStatus());
            assertEquals("TO_VERIFY", phase.getDispute());
            assertTrue(!PaymentPhaseLedger.isIncomplete(phase));
        });
    }

    @Test
    void parsesClauseNumberEmbeddedInProse() {
        assertEquals("3.1", PaymentPhaseLedger.clauseNo("合同3.1条约定项目方支付30%"));
        assertEquals("3.2", PaymentPhaseLedger.clauseNo("3.2 ... 30% ... 435840.90元"));
    }

    @Test
    void reconcileBackfillsFromPageFactsWhenModelOmitsPhases() {
        CaseOrganizeSnapshot organize = new CaseOrganizeSnapshot();
        assertTrue(ContractPaymentPlanReconciler.reconcile(pageFactsSync(), organize));
        assertEquals(4, organize.getPaymentPhases().size());
        assertEquals("3.4", organize.getPaymentPhases().get(3).getPhase());
    }

    @Test
    void reconcilePreservesP03PerPhaseAssessmentAndDispute() {
        CaseOrganizeSnapshot organize = new CaseOrganizeSnapshot();
        ContractPaymentPhase assessed = new ContractPaymentPhase();
        assessed.setPhase("3.2");
        assessed.setConditionStatus("PROVEN");
        assessed.setClaimStatus("DUE");
        assessed.setDispute("发票交付时间存在争议");
        organize.setPaymentPhases(List.of(assessed));

        assertTrue(ContractPaymentPlanReconciler.reconcile(pageFactsSync(), organize));

        ContractPaymentPhase phase32 = organize.getPaymentPhases().stream()
                .filter(phase -> "3.2".equals(phase.getPhase())).findFirst().orElseThrow();
        assertEquals("PROVEN", phase32.getConditionStatus());
        assertEquals("DUE", phase32.getClaimStatus());
        assertEquals("发票交付时间存在争议", phase32.getDispute());
    }

    @Test
    void coverageGuardThrowsMissingWhenModelOmitsPhases() {
        CaseOrganizeSnapshot organize = new CaseOrganizeSnapshot();
        organize.setCauseOfAction("买卖合同纠纷");
        IllegalArgumentException ex = assertThrows(
                IllegalArgumentException.class,
                () -> ContractPaymentTermsCoverageGuard.enforceModelOutput(pageFactsSync(), organize));
        assertTrue(ex.getMessage().startsWith("P03_PAYMENT_PHASES_MISSING"));
    }

    @Test
    void coverageGuardThrowsCountMismatchWhenAPhaseIsDropped() {
        CaseOrganizeSnapshot organize = new CaseOrganizeSnapshot();
        organize.setCauseOfAction("买卖合同纠纷");
        organize.setPaymentPhases(new ArrayList<>(PaymentPhaseLedger.from(pageFactsSync()).phases().subList(0, 3)));
        IllegalArgumentException ex = assertThrows(
                IllegalArgumentException.class,
                () -> ContractPaymentTermsCoverageGuard.enforce(pageFactsSync(), organize));
        assertTrue(ex.getMessage().startsWith("P03_PAYMENT_PHASE_COUNT_MISMATCH"));
    }

    @Test
    void coverageGuardThrowsIncompleteWhenSourceMissing() {
        CaseOrganizeSnapshot organize = new CaseOrganizeSnapshot();
        organize.setCauseOfAction("买卖合同纠纷");
        organize.setPaymentPhases(new ArrayList<>());
        for (String no : List.of("3.1", "3.2", "3.3", "3.4")) {
            ContractPaymentPhase phase = new ContractPaymentPhase();
            phase.setPhase(no);
            phase.setRatio("30%");
            phase.setConditions("签约后支付");
            organize.getPaymentPhases().add(phase);
        }
        IllegalArgumentException ex = assertThrows(
                IllegalArgumentException.class,
                () -> ContractPaymentTermsCoverageGuard.enforce(pageFactsSync(), organize));
        assertTrue(ex.getMessage().startsWith("P03_PAYMENT_PHASE_INCOMPLETE"));
    }

    @Test
    void planIsIncompleteWhenExpectedPhaseOrRequiredFieldIsMissing() {
        CaseOrganizeSnapshot organize = new CaseOrganizeSnapshot();
        organize.setPaymentPhases(new ArrayList<>(PaymentPhaseLedger.from(pageFactsSync()).phases()));
        assertTrue(!PaymentPhaseLedger.hasIncompletePlan(pageFactsSync(), organize));

        organize.getPaymentPhases().remove(2);
        assertTrue(PaymentPhaseLedger.hasIncompletePlan(pageFactsSync(), organize));

        organize.setPaymentPhases(new ArrayList<>(PaymentPhaseLedger.from(pageFactsSync()).phases()));
        organize.getPaymentPhases().get(1).setConditionStatus(null);
        assertTrue(PaymentPhaseLedger.hasIncompletePlan(pageFactsSync(), organize));

        organize.setPaymentPhases(new ArrayList<>(PaymentPhaseLedger.from(pageFactsSync()).phases()));
        organize.getPaymentPhases().get(1).setDispute(null);
        assertTrue(PaymentPhaseLedger.hasIncompletePlan(pageFactsSync(), organize));
    }

    @Test
    void userArrearsClaimDoesNotMarkPhasesDue() {
        List<ContractPaymentPhase> phases = PaymentPhaseLedger.from(pageFactsSync()).phases();
        for (ContractPaymentPhase phase : phases) {
            assertEquals("UNPROVEN", phase.getConditionStatus());
            assertEquals("NOT_CONFIRMED", phase.getClaimStatus());
        }
    }

    @Test
    void phase34UsesPageRangeWhenSpanningMultiplePages() {
        List<ContractPaymentPhase> phases = PaymentPhaseLedger.from(pageFactsSync()).phases();
        ContractPaymentPhase phase34 = phases.stream()
                .filter(p -> "3.4".equals(p.getPhase()))
                .findFirst()
                .orElseThrow();
        assertEquals("采购合同.pdf:p.3--4", phase34.getSource());
        assertTrue(phase34.getEvidencePages().stream().anyMatch(p -> p.contains("p.3--4")));
    }

    static CaseSyncSnapshot pageFactsSync() {
        CaseSyncSnapshot sync = new CaseSyncSnapshot();
        sync.setSummary("买卖合同纠纷，用户主张尚欠1,016,962.10元");
        sync.setAttachmentDigest(List.of("【采购合同.pdf】页段原子事实已持久化"));
        sync.setAttachmentFactPacks(List.of("""
                {"attachmentId":"att-contract","facts":[
                 {"factId":"fact-31","type":"PAYMENT","pageFrom":3,"quote":"3.1 ... 30% ... 435840.90元，项目方支付30%且乙方开票后7个工作日",
                  "payload":{"phase":"3.1","conditions":"项目方支付30%且乙方开票"}},
                 {"factId":"fact-32","type":"PAYMENT","pageFrom":3,"quote":"3.2 ... 30% ... 435840.90元",
                  "payload":{"phase":"3.2"}},
                 {"factId":"fact-33","type":"PAYMENT","pageFrom":3,"quote":"3.3 ... 37% ... 537537.11元",
                  "payload":{"phase":"3.3"}},
                 {"factId":"fact-34","type":"PAYMENT","pageFrom":3,"pageTo":4,"quote":"3.4 ... 3% ... 43584.09元",
                  "payload":{"phase":"3.4"}}
                ]}
                """));
        return sync;
    }
}
