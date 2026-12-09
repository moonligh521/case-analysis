package com.moonligh.caseanalysis.service.caseanalysis.retrieval;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.moonligh.caseanalysis.domain.document.res.DocumentPanelItem;
import com.moonligh.caseanalysis.infra.caseanalysis.CaseAnalysisSessionDocument;
import com.moonligh.caseanalysis.infra.pkulaw.PkuLawProperties;
import java.util.List;
import org.junit.jupiter.api.Test;

class SessionRetrievalReuseTest {

    @Test
    void shouldReuseWhenFlagOnAndHitsPresent() {
        PkuLawProperties props = new PkuLawProperties();
        props.setReuseDisputeRetrieval(true);
        CaseAnalysisSessionDocument doc = new CaseAnalysisSessionDocument();
        DocumentPanelItem hit = new DocumentPanelItem();
        hit.setRetrievalHitId("hit-1");
        doc.setCaseHits(List.of(hit));

        assertTrue(SessionRetrievalReuse.shouldReuse(props, doc));
        assertEquals(1, SessionRetrievalReuse.copyCases(doc).size());
    }

    @Test
    void shouldNotReuseWhenEmpty() {
        PkuLawProperties props = new PkuLawProperties();
        props.setReuseDisputeRetrieval(true);
        CaseAnalysisSessionDocument doc = new CaseAnalysisSessionDocument();
        assertFalse(SessionRetrievalReuse.shouldReuse(props, doc));
    }

    @Test
    void limitIssuesCapsToCaseQueryMaxDisputes() {
        PkuLawProperties props = new PkuLawProperties();
        props.setCaseQueryMaxDisputes(2);
        List<String> limited = SessionRetrievalReuse.limitIssues(List.of("a", "b", "c", "d"), props);
        assertEquals(List.of("a", "b"), limited);
    }
}
