package com.moonligh.caseanalysis.analysis;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class CaseTypeProfileTest {

    @Test
    void routesContractDisputeToContractProfile() {
        assertEquals(CaseTypeProfile.CONTRACT, CaseTypeProfile.resolve("买卖合同纠纷"));
        assertTrue(CaseTypeProfile.CONTRACT.requiresPaymentPlan());
    }

    @Test
    void routesTortDisputeWithoutPaymentPlan() {
        assertEquals(CaseTypeProfile.TORT, CaseTypeProfile.resolve("机动车交通事故责任纠纷"));
        assertEquals(CaseTypeProfile.TORT, CaseTypeProfile.resolve("产品责任纠纷"));
        assertFalse(CaseTypeProfile.TORT.requiresPaymentPlan());
    }

    @Test
    void routesMixedCauseForHumanConfirmation() {
        assertEquals(CaseTypeProfile.MIXED, CaseTypeProfile.resolve("合同纠纷及产品责任纠纷"));
        assertFalse(CaseTypeProfile.MIXED.requiresPaymentPlan());
    }

    @Test
    void leavesUnknownCauseUnresolved() {
        assertEquals(CaseTypeProfile.UNRESOLVED, CaseTypeProfile.resolve("其他纠纷"));
        assertEquals(CaseTypeProfile.UNRESOLVED, CaseTypeProfile.resolve(null));
        assertFalse(CaseTypeProfile.UNRESOLVED.requiresPaymentPlan());
    }
}
