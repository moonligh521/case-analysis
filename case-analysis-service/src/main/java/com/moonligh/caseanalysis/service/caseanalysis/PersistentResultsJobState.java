package com.moonligh.caseanalysis.service.caseanalysis;

import com.moonligh.caseanalysis.infra.caseanalysis.CaseAnalysisSessionDocument;

/** Pure state transitions for the results outbox persisted in the session snapshot. */
final class PersistentResultsJobState {
    private PersistentResultsJobState() {}

    static void register(
            CaseAnalysisSessionDocument doc, String jobId, Integer tabCode, String nextStepActionId) {
        doc.setAsyncJobId(jobId);
        doc.setAsyncJobType("RESULTS");
        doc.setAsyncJobStatus("PENDING");
        doc.setAsyncJobTab(tabCode);
        doc.setAsyncJobNextStepActionId(nextStepActionId);
        doc.setAsyncJobLeaseUntilMs(null);
        doc.setAsyncJobLastError(null);
    }

    static boolean claim(CaseAnalysisSessionDocument doc, long now, long leaseMillis) {
        boolean claimable = "PENDING".equals(doc.getAsyncJobStatus())
                || ("CLAIMED".equals(doc.getAsyncJobStatus())
                    && doc.getAsyncJobLeaseUntilMs() != null
                    && doc.getAsyncJobLeaseUntilMs() <= now);
        if (!claimable) return false;
        doc.setAsyncJobStatus("CLAIMED");
        doc.setAsyncJobLeaseUntilMs(now + leaseMillis);
        return true;
    }

    static void release(CaseAnalysisSessionDocument doc, String message) {
        doc.setAsyncJobStatus("PENDING");
        doc.setAsyncJobLeaseUntilMs(null);
        doc.setAsyncJobLastError(message);
    }

    static void complete(CaseAnalysisSessionDocument doc, boolean failed) {
        doc.setAsyncJobStatus(failed ? "FAILED" : "SUCCEEDED");
        doc.setAsyncJobLeaseUntilMs(null);
    }
}
