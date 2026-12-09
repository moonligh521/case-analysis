package com.moonligh.caseanalysis.service.caseanalysis.quality;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.moonligh.caseanalysis.domain.caseanalysis.model.CaseAnalysisResults;
import com.moonligh.caseanalysis.domain.caseanalysis.model.CaseGuardResult;
import com.moonligh.caseanalysis.domain.caseanalysis.model.CaseOrganizeSnapshot;
import com.moonligh.caseanalysis.domain.caseanalysis.model.ContractPaymentPhase;
import com.moonligh.caseanalysis.domain.caseanalysis.model.NodeRunRecord;
import com.moonligh.caseanalysis.infra.caseanalysis.CaseAnalysisSessionDocument;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

class SourceIdBackfillerTest {

    private final SourceIdBackfiller backfiller = new SourceIdBackfiller();

    @Test
    void backfillsFromPaymentPhaseFactIdsWhenEmpty() {
        CaseAnalysisResults results = new CaseAnalysisResults();
        CaseOrganizeSnapshot organize = new CaseOrganizeSnapshot();
        ContractPaymentPhase phase = new ContractPaymentPhase();
        phase.setEvidenceFactIds(List.of("fact-31", "fact-32"));
        organize.setPaymentPhases(List.of(phase));
        backfiller.backfill(results, organize);
        assertEquals(List.of("fact-31", "fact-32"), results.getOpinion().getSourceIds());
        assertFalse(results.getLawApply().getSourceIds().isEmpty());
    }

    @Test
    void backfillsFromSessionCatalogWhenPaymentFactsMissingThenToolGatePasses() {
        CaseAnalysisSessionDocument doc = new CaseAnalysisSessionDocument();
        doc.setNodeRuns(List.of(NodeRunRecord.builder()
                .meta(Map.of("toolEvidence", List.of(Map.of("toolType", "RAG", "sourceId", "fact-ocr-1"))))
                .build()));
        CaseAnalysisResults results = new CaseAnalysisResults();
        results.getOpinion().setTitle("当前争点法律意见");
        results.getOpinion().setSections(List.of(new java.util.LinkedHashMap<>(Map.of("heading", "争点"))));
        CaseGuardResult guard = new CaseGuardResult();
        guard.setPassed(true);

        backfiller.backfill(results, new CaseOrganizeSnapshot(), guard, List.of(), List.of(), null, doc);

        assertTrue(results.getOpinion().getSourceIds().contains("fact-ocr-1"));
        new ToolEvidenceConsistencyGate(new ObjectMapper()).enforce(doc, results, guard);
        assertTrue(guard.getIssueItems() == null
                || guard.getIssueItems().stream().noneMatch(i -> "TOOL_EVIDENCE_UNREFERENCED".equals(i.getCode())));
    }
}
