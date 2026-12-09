package com.moonligh.caseanalysis.service.caseanalysis.quality;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.moonligh.caseanalysis.domain.caseanalysis.model.CaseAnalysisResults;
import com.moonligh.caseanalysis.domain.caseanalysis.model.RetrievalClosureRecord;
import com.moonligh.caseanalysis.domain.document.res.DocumentPanelItem;
import com.moonligh.caseanalysis.infra.caseanalysis.CaseAnalysisSessionDocument;
import com.moonligh.caseanalysis.service.caseanalysis.pipeline.CaseAnalysisContext;
import com.moonligh.caseanalysis.service.caseanalysis.retrieval.RetrievalHitLifecycle;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

class EvidenceSnapshotCitationGateTest {

    @Test
    void trimsUnknownSourceIdsAndMarksConsumed() {
        CitationResolutionService resolution = new CitationResolutionService();
        EvidenceSnapshotCitationGate gate = new EvidenceSnapshotCitationGate(new CitationExactHitGate(resolution));

        CaseAnalysisResults results = new CaseAnalysisResults();
        results.getOpinion().setSourceIds(new ArrayList<>(List.of("hit-law-1", "invented-law")));
        DocumentPanelItem statute = new DocumentPanelItem();
        statute.setRetrievalHitId("hit-law-1");
        statute.setName("民法典");
        statute.setArticleNo("第五百七十九条");

        CaseAnalysisSessionDocument doc = new CaseAnalysisSessionDocument();
        RetrievalClosureRecord closure = new RetrievalClosureRecord();
        closure.setCandidateHitIds(new ArrayList<>(List.of("hit-law-1")));
        doc.setRetrievalClosures(new ArrayList<>(List.of(closure)));
        CaseAnalysisContext ctx = new CaseAnalysisContext();
        ctx.setDoc(doc);
        ctx.setResults(results);
        ctx.setStatuteHits(List.of(statute));
        ctx.setCaseHits(List.of());

        EvidenceSnapshotCitationGate.CitationValidationResult out = gate.validateAndTrim(ctx, "P08");

        assertEquals(List.of("hit-law-1"), results.getOpinion().getSourceIds());
        assertTrue(out.unknownReferences().contains("invented-law"));
        assertTrue(out.resolvedSourceIds().contains("hit-law-1"));
        @SuppressWarnings("unchecked")
        Map<String, Object> consumed = (Map<String, Object>) doc.getSpecialResearchMeta().get("consumedByTabs");
        assertTrue(((List<?>) consumed.get("hit-law-1")).contains("P08"));
        assertEquals(RetrievalHitLifecycle.CONSUMED.name(), consumed.get("hit-law-1:lifecycle"));
        assertEquals(List.of("P08"), closure.getUsedBy());
        assertEquals(RetrievalHitLifecycle.CONSUMED_BY_TAB.name(), closure.getLifecycleStatus());
    }
}
