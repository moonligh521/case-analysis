package com.moonligh.caseanalysis.service.caseanalysis;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.moonligh.caseanalysis.analysis.InMemoryCaseRunScheduler;
import com.moonligh.caseanalysis.analysis.execution.ExecutionObservabilityProperties;
import com.moonligh.caseanalysis.analysis.execution.ExecutionTraceScope;
import com.moonligh.caseanalysis.infra.caseanalysis.CaseAnalysisSessionDocument;
import java.util.Map;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

class DualWriteNodeRunFacadeTest {

    @AfterEach
    void clearTrace() {
        new ExecutionTraceScope(new ExecutionObservabilityProperties(), null).close();
    }

    @Test
    void resultTabUsesSameRunIdOnSnapshotAndScheduler() {
        InMemoryCaseRunScheduler scheduler = new InMemoryCaseRunScheduler();
        DualWriteNodeRunFacade facade = new DualWriteNodeRunFacade(scheduler);
        CaseAnalysisSessionDocument doc = new CaseAnalysisSessionDocument();
        doc.setSessionId("sess-1");
        doc.setResultVersion(3);

        String runId = facade.startResultTab(doc, "P06", "tab=judgment");
        facade.claim(runId);
        facade.succeed(doc, runId, Map.of("tab", "judgment"));

        assertEquals(runId, doc.getNodeRuns().get(0).getRunId());
        assertEquals("SUCCEEDED", doc.getNodeRuns().get(0).getStatus());
        assertEquals("SUCCEEDED", scheduler.findByRunId(runId).orElseThrow().status());
        assertEquals("fact-v3", scheduler.findByRunId(runId).orElseThrow().inputRevision());
        assertTrue(facade.findSchedulerRun(runId).orElseThrow().metrics().containsKey("elapsedMs"));
    }

    @Test
    void claimPreservesNodeCodeOnTraceScope() {
        InMemoryCaseRunScheduler scheduler = new InMemoryCaseRunScheduler();
        ExecutionTraceScope scope = new ExecutionTraceScope(new ExecutionObservabilityProperties(), null);
        DualWriteNodeRunFacade facade = new DualWriteNodeRunFacade(scheduler, scope, null);
        CaseAnalysisSessionDocument doc = new CaseAnalysisSessionDocument();
        doc.setSessionId("sess-claim");
        doc.setResultVersion(1);

        String runId = facade.startResultTab(doc, "P07", "tab=lawApply");
        assertEquals("P07", scope.current().nodeCode());
        facade.claim(runId);
        assertEquals("P07", scope.current().nodeCode());
        assertEquals(runId, scope.current().runId());
    }

    @Test
    void nullSchedulerStillWritesSnapshot() {
        DualWriteNodeRunFacade facade = new DualWriteNodeRunFacade(null);
        CaseAnalysisSessionDocument doc = new CaseAnalysisSessionDocument();
        String runId = facade.startResultTab(doc, "P09", "tab=evidence");
        facade.fail(doc, runId, "TAB_FAILED", "boom");
        assertEquals("FAILED", doc.getNodeRuns().get(0).getStatus());
    }
}
