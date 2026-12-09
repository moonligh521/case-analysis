package com.moonligh.caseanalysis.service.caseanalysis.quality;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.moonligh.caseanalysis.domain.caseanalysis.model.CaseOrganizeSnapshot;
import com.moonligh.caseanalysis.domain.caseanalysis.model.CaseSyncSnapshot;
import com.moonligh.caseanalysis.domain.caseanalysis.model.ContractPaymentPhase;
import java.util.ArrayList;
import org.junit.jupiter.api.Test;

class ContractPaymentTermsCoverageGuardTest {

    @Test
    void throwsWhenModelOmitsPhasesEvenIfFactsMentionPercent() {
        CaseOrganizeSnapshot organize = new CaseOrganizeSnapshot();
        organize.setCauseOfAction("买卖合同纠纷");
        organize.setFacts(java.util.List.of("[材料:采购合同.pdf · p.3] 第一期30%在项目方付款且开票后支付；尾款3%质保期届满支付。"));
        IllegalArgumentException ex = assertThrows(
                IllegalArgumentException.class,
                () -> ContractPaymentTermsCoverageGuard.enforce(PaymentPhaseLedgerTest.pageFactsSync(), organize));
        assertTrue(ex.getMessage().startsWith("P03_PAYMENT_PHASES_MISSING"));
    }

    @Test
    void acceptsCompleteLedgerBackfill() {
        CaseSyncSnapshot sync = PaymentPhaseLedgerTest.pageFactsSync();
        CaseOrganizeSnapshot organize = new CaseOrganizeSnapshot();
        organize.setCauseOfAction("买卖合同纠纷");
        organize.setPaymentPhases(new ArrayList<>(PaymentPhaseLedger.from(sync).phases()));
        assertDoesNotThrow(() -> ContractPaymentTermsCoverageGuard.enforce(sync, organize));
    }

    @Test
    void incompletePhaseStillFailsAfterCountMatches() {
        CaseSyncSnapshot sync = PaymentPhaseLedgerTest.pageFactsSync();
        CaseOrganizeSnapshot organize = new CaseOrganizeSnapshot();
        organize.setCauseOfAction("买卖合同纠纷");
        organize.setPaymentPhases(new ArrayList<>());
        for (ContractPaymentPhase src : PaymentPhaseLedger.from(sync).phases()) {
            ContractPaymentPhase copy = new ContractPaymentPhase();
            copy.setPhase(src.getPhase());
            copy.setRatio(src.getRatio());
            copy.setConditions(src.getConditions());
            organize.getPaymentPhases().add(copy);
        }
        IllegalArgumentException ex = assertThrows(
                IllegalArgumentException.class,
                () -> ContractPaymentTermsCoverageGuard.enforce(sync, organize));
        assertTrue(ex.getMessage().startsWith("P03_PAYMENT_PHASE_INCOMPLETE"));
    }
}
