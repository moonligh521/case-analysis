package com.moonligh.caseanalysis.service.caseanalysis.quality;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.moonligh.caseanalysis.domain.caseanalysis.enums.PaymentConditionStatus;
import com.moonligh.caseanalysis.domain.caseanalysis.model.ContractPaymentPhase;
import com.moonligh.caseanalysis.domain.caseanalysis.model.PaymentConditionItem;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.Test;

class PaymentConditionStateMachineTest {

    @Test
    void clauseWithoutAcceptanceInvoicePaymentEvidenceIsUnproven() {
        ContractPaymentPhase phase = new ContractPaymentPhase();
        phase.setPhase("3.2");
        phase.setConditions("初验合格后30日内支付合同价款30%，并开具发票");
        phase.setSource("采购合同.pdf:p.3");
        phase.getEvidenceFactIds().add("f-clause-3.2");
        phase.getClauseSourceIds().add("f-clause-3.2");
        PaymentConditionItem acceptance = item("INITIAL_ACCEPTANCE", "初验");
        PaymentConditionItem invoice = item("INVOICE_DELIVERED", "发票");
        phase.setConditionItems(new ArrayList<>(List.of(acceptance, invoice)));

        P03EvidenceLedger ledger = new P03EvidenceLedger(
                List.of(phase),
                List.of(new EvidenceFact(
                        "PAYMENT", "合同约定初验后付30%", "采购合同.pdf", "f-clause-3.2", 3, "CONFIRMED")),
                List.of(),
                "hash",
                Set.of());

        List<ContractPaymentPhase> out =
                PaymentConditionStateMachine.normalize(List.of(phase), ledger);

        assertEquals(1, out.size());
        assertEquals(PaymentConditionStatus.UNPROVEN.name(), out.get(0).getConditionStatus());
        assertTrue(out.get(0).getMissingEvidenceTypes().contains("INITIAL_ACCEPTANCE")
                || out.get(0).getMissingEvidenceTypes().contains("INVOICE_DELIVERED"));
    }

    @Test
    void allMatchedEvidenceBecomesConditionProven() {
        ContractPaymentPhase phase = new ContractPaymentPhase();
        phase.setPhase("3.1");
        phase.setConditions("签约后预付30%");
        phase.getClauseSourceIds().add("f-clause");
        phase.getEvidenceFactIds().add("f-clause");
        PaymentConditionItem signed = item("CONTRACT_SIGNED", "签约");
        phase.setConditionItems(new ArrayList<>(List.of(signed)));

        List<EvidenceFact> facts = List.of(
                new EvidenceFact("CONTRACT", "甲方：甲公司 乙方：乙公司 签约", "合同.pdf", "f-clause", 1, "CONFIRMED"),
                new EvidenceFact("PAYMENT", "已支付预付款", "回单.pdf", "f-pay", 1, "CONFIRMED"));

        P03EvidenceLedger ledger = new P03EvidenceLedger(List.of(phase), facts, List.of(), "h", Set.of());
        // Mark condition item matched via evidence ids that state machine will attach
        List<ContractPaymentPhase> out = PaymentConditionStateMachine.normalize(List.of(phase), ledger);
        assertEquals(PaymentConditionStatus.CONDITION_PROVEN.name(), out.get(0).getConditionStatus());
    }

    @Test
    void conflictingAcceptanceEvidenceIsConflicted() {
        ContractPaymentPhase phase = new ContractPaymentPhase();
        phase.setPhase("3.3");
        phase.setConditions("终验合格后支付");
        phase.getClauseSourceIds().add("f-clause");
        phase.setConditionItems(new ArrayList<>(List.of(item("FINAL_ACCEPTANCE", "终验"))));

        List<EvidenceFact> facts = List.of(
                new EvidenceFact("ACCEPTANCE", "终验合格", "验收.pdf", "f-ok", 1, "CONFIRMED"),
                new EvidenceFact("ACCEPTANCE", "验收存在整改/关联待核", "验收.pdf", "f-risk", 2, "RISK"));

        P03EvidenceLedger ledger = new P03EvidenceLedger(List.of(phase), facts, List.of(), "h", Set.of());
        List<ContractPaymentPhase> out = PaymentConditionStateMachine.normalize(List.of(phase), ledger);
        assertEquals(PaymentConditionStatus.CONFLICTED.name(), out.get(0).getConditionStatus());
    }

    private static PaymentConditionItem item(String code, String desc) {
        PaymentConditionItem i = new PaymentConditionItem();
        i.setCode(code);
        i.setDescription(desc);
        i.setProofStatus("UNPROVEN");
        return i;
    }
}
