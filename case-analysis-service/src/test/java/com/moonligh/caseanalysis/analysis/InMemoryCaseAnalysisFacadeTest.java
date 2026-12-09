package com.moonligh.caseanalysis.analysis;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class InMemoryCaseAnalysisFacadeTest {

    @Test
    void publishesReadOnlyResultAndPreservesBlockedGuard() {
        InMemoryCaseAnalysisFacade facade = new InMemoryCaseAnalysisFacade();
        PublishedCaseResult blocked = new PublishedCaseResult(
                "sess-1",
                3,
                "买卖合同纠纷",
                CaseTypeProfile.CONTRACT,
                P11FailClosedPolicy.BLOCKED,
                "citation missing");

        facade.publish(blocked);

        PublishedCaseResult loaded = facade.publishedResult("sess-1").orElseThrow();
        assertEquals(3, loaded.version());
        assertEquals(CaseTypeProfile.CONTRACT, loaded.profile());
        assertEquals(P11FailClosedPolicy.BLOCKED, loaded.guardStatus());
        assertTrue(loaded.blocked());
        assertEquals(3, facade.currentVersion("sess-1"));
        assertTrue(facade.publishedResult("missing").isEmpty());
    }

    @Test
    void resolveProfileDoesNotInventTortPaymentGates() {
        CaseAnalysisFacade facade = new InMemoryCaseAnalysisFacade();
        assertEquals(CaseTypeProfile.TORT, facade.resolveProfile("人身损害赔偿纠纷"));
        assertEquals(CaseTypeProfile.CONTRACT, facade.resolveProfile("买卖合同纠纷"));
    }
}
