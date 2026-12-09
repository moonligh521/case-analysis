package com.moonligh.caseanalysis.infra.analysis;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.moonligh.caseanalysis.analysis.CaseTypeProfile;
import com.moonligh.caseanalysis.analysis.P11FailClosedPolicy;
import com.moonligh.caseanalysis.analysis.PublishedCaseResult;
import org.junit.jupiter.api.Test;

class CaseAnalysisFacadeAdapterTest {

    @Test
    void overlayPublishPreservesBlockedStatusWithoutOrchestrator() {
        CaseAnalysisFacadeAdapter adapter = new CaseAnalysisFacadeAdapter(null);
        adapter.publish(new PublishedCaseResult(
                "sess-1", 2, "买卖合同纠纷", CaseTypeProfile.CONTRACT, P11FailClosedPolicy.BLOCKED, "blocked"));

        PublishedCaseResult loaded = adapter.publishedResult("sess-1").orElseThrow();
        assertEquals(P11FailClosedPolicy.BLOCKED, loaded.guardStatus());
        assertTrue(loaded.blocked());
        assertEquals(CaseTypeProfile.TORT, adapter.resolveProfile("产品责任纠纷"));
        assertTrue(adapter.publishedResult("missing").isEmpty());
    }
}
