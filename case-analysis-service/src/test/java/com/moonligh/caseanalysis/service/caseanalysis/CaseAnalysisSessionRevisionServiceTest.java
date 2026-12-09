package com.moonligh.caseanalysis.service.caseanalysis;

import static org.junit.jupiter.api.Assertions.assertEquals;

import com.moonligh.caseanalysis.domain.caseanalysis.enums.RevisionLayer;
import com.moonligh.caseanalysis.infra.caseanalysis.CaseAnalysisSessionDocument;
import org.junit.jupiter.api.Test;

class CaseAnalysisSessionRevisionServiceTest {

    private final CaseAnalysisSessionRevisionService service = new CaseAnalysisSessionRevisionService();

    @Test
    void treatsMissingRevisionsAsZero() {
        CaseAnalysisSessionDocument doc = new CaseAnalysisSessionDocument();

        assertEquals(0L, service.current(doc, RevisionLayer.INPUT));
        assertEquals(0L, service.current(doc, RevisionLayer.FACT));
        assertEquals(0L, service.current(doc, RevisionLayer.ISSUE));
    }

    @Test
    void advancingFactAlsoInvalidatesIssueRevision() {
        CaseAnalysisSessionDocument doc = CaseAnalysisSessionDocument.builder()
                .inputRevision(4L)
                .factRevision(7L)
                .issueRevision(9L)
                .build();

        service.advance(doc, RevisionLayer.FACT);

        assertEquals(4L, doc.getInputRevision());
        assertEquals(8L, doc.getFactRevision());
        assertEquals(10L, doc.getIssueRevision());
    }
}
