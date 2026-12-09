package com.moonligh.caseanalysis.service.caseanalysis;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.moonligh.caseanalysis.infra.caseanalysis.CaseAnalysisSessionDocument;
import org.junit.jupiter.api.Test;

class PersistentResultsJobStateTest {
    @Test
    void queueRejectionReturnsClaimToPendingAndRestartCanClaim() {
        CaseAnalysisSessionDocument doc = new CaseAnalysisSessionDocument();
        PersistentResultsJobState.register(doc, "job-1", 2, "next-action");
        assertTrue(PersistentResultsJobState.claim(doc, 1000L, 2000L));
        assertFalse(PersistentResultsJobState.claim(doc, 1500L, 2000L));

        PersistentResultsJobState.release(doc, "queue rejected");
        assertTrue(PersistentResultsJobState.claim(doc, 1600L, 2000L));
    }

    @Test
    void expiredCrashLeaseIsRecoverableButCompletedJobIsNot() {
        CaseAnalysisSessionDocument doc = new CaseAnalysisSessionDocument();
        PersistentResultsJobState.register(doc, "job-1", null, null);
        assertTrue(PersistentResultsJobState.claim(doc, 1000L, 2000L));
        assertTrue(PersistentResultsJobState.claim(doc, 3001L, 2000L));
        PersistentResultsJobState.complete(doc, false);
        assertFalse(PersistentResultsJobState.claim(doc, 9000L, 2000L));
    }
}
