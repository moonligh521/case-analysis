package com.moonligh.caseanalysis.service.caseanalysis.quality;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.moonligh.caseanalysis.domain.caseanalysis.model.CaseDisputeItem;
import com.moonligh.caseanalysis.domain.caseanalysis.model.CaseOrganizeSnapshot;
import com.moonligh.caseanalysis.domain.caseanalysis.model.ContractPaymentPhase;
import java.util.List;
import org.junit.jupiter.api.Test;

class PaymentPlanConsistencyGateTest {
    @Test
    void replacesStaleMissingPaymentDetailAssertionWhenLedgerExists() {
        CaseDisputeItem item = new CaseDisputeItem();
        item.setFactBasis("合同总价已知，但各期具体金额、比例、触发条件未提供。");
        CaseOrganizeSnapshot organize = new CaseOrganizeSnapshot();
        organize.setPaymentPhases(List.of(new ContractPaymentPhase(), new ContractPaymentPhase()));

        new PaymentPlanConsistencyGate().enforce(List.of(item), organize);

        assertFalse(item.getFactBasis().contains("未提供"));
        assertTrue(item.getFactBasis().contains("实际成就证据尚待核验"));
    }

    @Test
    void rewritesRound28FourPhaseMissingVariantAcrossAllFields() {
        CaseDisputeItem item = new CaseDisputeItem();
        item.setTitle("分四期的具体金额、比例、触发条件未提供");
        item.setFactBasis("合同总价已知，但分四期的具体金额、比例、触发条件未提供。");
        item.setElaboration("明细未载明，付款节点未提供。");
        item.setRetrievalQuery("分四期的具体金额、比例、触发条件未提供 买卖合同");
        CaseOrganizeSnapshot organize = new CaseOrganizeSnapshot();
        ContractPaymentPhase a = new ContractPaymentPhase();
        a.setPhase("3.1");
        ContractPaymentPhase b = new ContractPaymentPhase();
        b.setPhase("3.2");
        organize.setPaymentPhases(List.of(a, b));

        PaymentPlanConsistencyGate.Projection projection =
                new PaymentPlanConsistencyGate().enforce(List.of(item), organize);

        assertTrue(projection.applied());
        assertTrue(projection.staleAssertionCount() >= 1);
        assertEquals(2, projection.phaseCount());
        assertFalse(item.getTitle().contains("未提供"));
        assertFalse(item.getFactBasis().contains("未提供"));
        assertFalse(item.getElaboration().contains("明细未载明"));
        assertFalse(item.getRetrievalQuery().contains("未提供"));
        assertTrue(item.getFactBasis().contains("实际成就证据尚待核验"));
    }

    @Test
    void doesNothingWhenFewerThanTwoPhases() {
        CaseDisputeItem item = new CaseDisputeItem();
        item.setFactBasis("分四期的具体金额、比例、触发条件未提供");
        CaseOrganizeSnapshot organize = new CaseOrganizeSnapshot();
        organize.setPaymentPhases(List.of(new ContractPaymentPhase()));

        new PaymentPlanConsistencyGate().enforce(List.of(item), organize);

        assertTrue(item.getFactBasis().contains("未提供"));
    }

    @Test
    void shouldPatchWhenTwoPhasesAndResidualFourPhaseAmountRemainsAfterEnforce() {
        CaseDisputeItem item = new CaseDisputeItem();
        item.setFactBasis("分四期的具体金额已列于补充协议");
        CaseOrganizeSnapshot organize = twoPhaseOrganize();

        PaymentPlanConsistencyGate.Projection projection =
                new PaymentPlanConsistencyGate().enforce(List.of(item), organize);

        assertEquals(2, projection.phaseCount());
        assertTrue(item.getFactBasis().contains("分四期的具体金额"));
        assertTrue(PaymentPlanConsistencyGate.shouldPatchStaleProjection(projection, List.of(item)));
    }

    @Test
    void shouldNotPatchWhenTwoPhasesAndRewriteClearsResidual() {
        CaseDisputeItem item = new CaseDisputeItem();
        item.setFactBasis("分四期的具体金额、比例、触发条件未提供");
        CaseOrganizeSnapshot organize = twoPhaseOrganize();

        PaymentPlanConsistencyGate.Projection projection =
                new PaymentPlanConsistencyGate().enforce(List.of(item), organize);

        assertEquals(2, projection.phaseCount());
        assertTrue(projection.applied());
        assertFalse(item.getFactBasis().contains("分四期的具体金额"));
        assertFalse(PaymentPlanConsistencyGate.shouldPatchStaleProjection(projection, List.of(item)));
    }

    @Test
    void shouldNotPatchWhenFewerThanTwoPhasesEvenIfResidualPhraseRemains() {
        CaseDisputeItem item = new CaseDisputeItem();
        item.setFactBasis("分四期的具体金额、比例、触发条件未提供");
        CaseOrganizeSnapshot organize = new CaseOrganizeSnapshot();
        organize.setPaymentPhases(List.of(new ContractPaymentPhase()));

        PaymentPlanConsistencyGate.Projection projection =
                new PaymentPlanConsistencyGate().enforce(List.of(item), organize);

        assertTrue(projection.phaseCount() < 2);
        assertTrue(item.getFactBasis().contains("分四期的具体金额"));
        assertFalse(PaymentPlanConsistencyGate.shouldPatchStaleProjection(projection, List.of(item)));
    }

    private static CaseOrganizeSnapshot twoPhaseOrganize() {
        CaseOrganizeSnapshot organize = new CaseOrganizeSnapshot();
        organize.setPaymentPhases(List.of(new ContractPaymentPhase(), new ContractPaymentPhase()));
        return organize;
    }
}
