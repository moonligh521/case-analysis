package com.moonligh.caseanalysis.service.caseanalysis.slo;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;

import com.moonligh.caseanalysis.domain.caseanalysis.model.NodeRunRecord;
import com.moonligh.caseanalysis.infra.caseanalysis.CaseAnalysisSessionDocument;
import com.moonligh.caseanalysis.service.caseanalysis.CaseAnalysisNodeRunSupport;
import java.util.ArrayList;
import org.junit.jupiter.api.Test;

class NodeRunTimingContextTest {

    @Test
    void bindAndClear() {
        CaseAnalysisSessionDocument doc = new CaseAnalysisSessionDocument();
        doc.setNodeRuns(new ArrayList<>());
        String runId = CaseAnalysisNodeRunSupport.start(doc, "RESULTS", "P06", "tab=judgment");
        NodeRunTimingContext.bind(doc, runId);
        assertNotNull(NodeRunTimingContext.current());
        CaseAnalysisNodeRunSupport.markRequestSent(doc, runId);
        CaseAnalysisNodeRunSupport.markFirstToken(doc, runId);
        CaseAnalysisNodeRunSupport.recordModelUsage(doc, runId, "qwen-test", 12, 34, null);
        NodeRunRecord run = doc.getNodeRuns().get(0);
        assertNotNull(run.getRequestSentAt());
        assertNotNull(run.getFirstTokenAt());
        assertEquals("qwen-test", run.getModelName());
        assertEquals(12, run.getInputTokens());
        assertEquals(34, run.getOutputTokens());
        NodeRunTimingContext.clear();
        assertNull(NodeRunTimingContext.current());
    }
}
