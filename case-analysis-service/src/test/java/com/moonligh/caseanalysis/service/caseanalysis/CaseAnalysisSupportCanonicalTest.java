package com.moonligh.caseanalysis.service.caseanalysis;

import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;

import com.moonligh.caseanalysis.domain.caseanalysis.enums.CaseAnalysisStepEnum;
import com.moonligh.caseanalysis.domain.caseanalysis.ledger.AnalysisIssue;
import com.moonligh.caseanalysis.domain.caseanalysis.ledger.AuthorityRef;
import com.moonligh.caseanalysis.domain.caseanalysis.ledger.IssueConclusion;
import com.moonligh.caseanalysis.domain.caseanalysis.ledger.EvidenceMatrixRow;
import com.moonligh.caseanalysis.domain.caseanalysis.ledger.ResearchQuestion;
import com.moonligh.caseanalysis.infra.caseanalysis.CaseAnalysisSessionDocument;
import com.moonligh.caseanalysis.service.caseanalysis.retrieval.CaseQueryComposer;
import java.util.List;
import org.junit.jupiter.api.Test;

class CaseAnalysisSupportCanonicalTest {

    @Test
    void factRevisionAdvanceClearsStaleCanonicalIssueLayer() {
        CaseAnalysisSupport support = new CaseAnalysisSupport(
                mock(SyncPayloadAssembler.class), mock(CaseQueryComposer.class));
        CaseAnalysisSessionDocument doc = new CaseAnalysisSessionDocument();
        doc.setAnalysisIssues(List.of(new AnalysisIssue()));
        doc.setResearchQuestions(List.of(new ResearchQuestion()));
        doc.setAuthorityRefs(List.of(new AuthorityRef()));
        doc.setIssueConclusions(List.of(new IssueConclusion()));
        doc.setEvidenceMatrix(List.of(new EvidenceMatrixRow()));
        doc.setResultProjectionRevision("1");

        support.clearDownstream(doc, CaseAnalysisStepEnum.ORGANIZE);

        assertTrue(doc.getAnalysisIssues().isEmpty());
        assertTrue(doc.getResearchQuestions().isEmpty());
        assertTrue(doc.getAuthorityRefs().isEmpty());
        assertTrue(doc.getIssueConclusions().isEmpty());
        assertTrue(doc.getEvidenceMatrix().isEmpty());
        assertTrue(doc.getResultProjectionRevision() == null);
    }
}
