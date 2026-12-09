package com.moonligh.caseanalysis.analysis.execution;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.moonligh.caseanalysis.domain.caseanalysis.model.CaseGuardIssue;
import com.moonligh.caseanalysis.domain.caseanalysis.model.CaseGuardResult;
import com.moonligh.caseanalysis.infra.caseanalysis.CaseAnalysisSessionDocument;
import com.moonligh.consult.framework.runtime.quality.FindingSeverity;
import com.moonligh.consult.framework.runtime.quality.InMemoryQualityFindingPort;
import com.moonligh.caseanalysis.service.caseanalysis.quality.PublishEligibilityPolicy;
import java.util.List;
import org.junit.jupiter.api.Test;

class P11QualityFindingAdapterTest {

    @Test
    void convertsGuardIssuesWithoutChangingEligibilityDecision() {
        CaseGuardResult guard = new CaseGuardResult();
        guard.setIssueItems(List.of(new CaseGuardIssue("EMPTY_PURIFY_REJECTED", "BLOCK", "opinion", "blocked")));
        PublishEligibilityPolicy.Decision decision =
                new PublishEligibilityPolicy.Decision(false, "BLOCKED_GUARD", "BLOCKED");
        assertEquals(FindingSeverity.BLOCK, P11QualityFindingAdapter.toFindings(guard, decision).get(0).severity());
        assertFalse(decision.publishable());
    }

    @Test
    void portOutageDoesNotThrow() {
        InMemoryQualityFindingPort port = new InMemoryQualityFindingPort();
        port.failNextWrite();
        P11QualityFindingAdapter adapter = new P11QualityFindingAdapter(port, true);
        CaseAnalysisSessionDocument doc = new CaseAnalysisSessionDocument();
        doc.setSessionId("sess-1");
        CaseGuardResult guard = new CaseGuardResult();
        guard.setIssueItems(List.of(new CaseGuardIssue("EMPTY_PURIFY_REJECTED", "BLOCK", "opinion", "blocked")));
        adapter.record(doc, guard, new PublishEligibilityPolicy.Decision(false, "BLOCKED_GUARD", "BLOCKED"));
        assertTrue(port.findByRunId("p11-sess-1").isEmpty());
    }
}
