package com.moonligh.caseanalysis.service.caseanalysis;

import static org.assertj.core.api.Assertions.assertThat;

import com.moonligh.caseanalysis.domain.caseanalysis.model.NodeRunRecord;
import com.moonligh.caseanalysis.infra.caseanalysis.CaseAnalysisSessionDocument;
import org.junit.jupiter.api.Test;

class CaseAnalysisNodeRunSupportTest {

    @Test
    void startAppendsRunningRun() {
        CaseAnalysisSessionDocument doc = new CaseAnalysisSessionDocument();
        String id = CaseAnalysisNodeRunSupport.start(doc, "DISPUTE", "P05", "disputeId=d1");
        assertThat(id).isNotBlank();
        assertThat(doc.getNodeRuns()).hasSize(1);
        assertThat(doc.getNodeRuns().get(0).getStatus()).isEqualTo("RUNNING");
    }

    @Test
    void ringBufferKeepsLast50() {
        CaseAnalysisSessionDocument doc = new CaseAnalysisSessionDocument();
        for (int i = 0; i < 55; i++) {
            CaseAnalysisNodeRunSupport.start(doc, "RESULTS", "P06", "tab=judgment");
        }
        assertThat(doc.getNodeRuns()).hasSize(50);
    }

    @Test
    void supersedeMarksOlderRunning() {
        CaseAnalysisSessionDocument doc = new CaseAnalysisSessionDocument();
        String old = CaseAnalysisNodeRunSupport.start(doc, "DISPUTE", "P04", null);
        CaseAnalysisNodeRunSupport.supersedeActive(doc, "DISPUTE");
        assertThat(find(doc, old).getStatus()).isEqualTo("SUPERSEDED");
    }

    @Test
    void listRunsNewestFirst() {
        CaseAnalysisSessionDocument doc = new CaseAnalysisSessionDocument();
        CaseAnalysisNodeRunSupport.start(doc, "DISPUTE", "P04", null);
        CaseAnalysisNodeRunSupport.start(doc, "DISPUTE", "P05", null);
        assertThat(CaseAnalysisNodeRunSupport.listRuns(doc))
                .extracting(NodeRunRecord::getPromptNode)
                .containsExactly("P05", "P04");
    }

    @Test
    void startWithExplicitRunIdDoesNotDuplicateSnapshot() {
        CaseAnalysisSessionDocument doc = new CaseAnalysisSessionDocument();
        String first = CaseAnalysisNodeRunSupport.start(doc, "RESULTS", "P06", "tab=judgment", "fixed-run");
        String second = CaseAnalysisNodeRunSupport.start(doc, "RESULTS", "P06", "tab=judgment", "fixed-run");
        assertThat(first).isEqualTo("fixed-run");
        assertThat(second).isEqualTo("fixed-run");
        assertThat(doc.getNodeRuns()).hasSize(1);
    }

    private static NodeRunRecord find(CaseAnalysisSessionDocument doc, String runId) {
        return doc.getNodeRuns().stream()
                .filter(r -> runId.equals(r.getRunId()))
                .findFirst()
                .orElseThrow();
    }
}
