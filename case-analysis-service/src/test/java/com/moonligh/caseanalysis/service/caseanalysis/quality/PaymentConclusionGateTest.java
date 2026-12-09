package com.moonligh.caseanalysis.service.caseanalysis.quality;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.moonligh.caseanalysis.domain.caseanalysis.model.CaseOrganizeSnapshot;
import com.moonligh.caseanalysis.domain.caseanalysis.model.ContractPaymentPhase;
import java.util.List;
import org.junit.jupiter.api.Test;

class PaymentConclusionGateTest {

    private final PaymentConclusionGate gate = new PaymentConclusionGate();

    @Test
    void negationDoesNotCountAsStrongConclusion() {
        CaseOrganizeSnapshot org = organizeUnproven("3.1");
        var findings = gate.validate(
                "opinion",
                "第3.1期触发条件尚未证明前，仅可作为待核分期主张，不得认定当然到期或当然支持。",
                org);
        assertTrue(findings.isEmpty(), findings.toString());
    }

    @Test
    void affirmativeDueBlocksUnprovenPhase() {
        CaseOrganizeSnapshot org = organizeUnproven("3.1");
        var findings = gate.validate("opinion", "第3.1期付款条件已成就，该期已到期，应当支付。", org);
        assertFalse(findings.isEmpty());
        assertTrue(findings.get(0).fieldPath().contains("3.1"));
    }

    private static CaseOrganizeSnapshot organizeUnproven(String phase) {
        CaseOrganizeSnapshot org = new CaseOrganizeSnapshot();
        ContractPaymentPhase p = new ContractPaymentPhase();
        p.setPhase(phase);
        p.setConditionStatus("UNPROVEN");
        org.setPaymentPhases(List.of(p));
        return org;
    }
}
