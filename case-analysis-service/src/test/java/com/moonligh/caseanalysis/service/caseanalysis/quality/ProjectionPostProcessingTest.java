package com.moonligh.caseanalysis.service.caseanalysis.quality;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.moonligh.caseanalysis.domain.caseanalysis.model.CaseAnalysisResults;
import com.moonligh.caseanalysis.domain.caseanalysis.model.CaseGuardResult;
import com.moonligh.caseanalysis.domain.caseanalysis.model.CaseOrganizeSnapshot;
import com.moonligh.caseanalysis.domain.caseanalysis.model.ContractPaymentPhase;
import java.util.List;
import org.junit.jupiter.api.Test;

class ProjectionPostProcessingTest {

    @Test
    void currentProjectionNeverRunsOpinionOrExtendFallback() {
        CaseAnalysisResults results = new CaseAnalysisResults();
        results.getOpinion().setIssueRevision("7");
        results.getOpinion().setTitle("投影意见");
        results.getExtend().setIssueRevision("7");
        CaseOrganizeSnapshot organize = new CaseOrganizeSnapshot();
        ContractPaymentPhase phase = new ContractPaymentPhase();
        phase.setPhase("3.1");
        phase.setConditions("RAW_ORGANIZE_CLAUSE");
        organize.setPaymentPhases(List.of(phase));
        CaseGuardResult guard = new CaseGuardResult();
        MinimumDeliverableGate gate =
                new MinimumDeliverableGate(new OpinionFallback(), new ExtendFallback());

        gate.enforce(results, organize, List.of(), List.of(), guard, true);

        assertEquals("投影意见", results.getOpinion().getTitle());
        assertTrue(results.getOpinion().getSections().isEmpty());
        assertTrue(results.getExtend().getItems().isEmpty());
        assertTrue(guard.getIssueItems().stream()
                .anyMatch(issue -> "PROJECTION_FALLBACK_BLOCKED".equals(issue.getCode())));
    }
}
