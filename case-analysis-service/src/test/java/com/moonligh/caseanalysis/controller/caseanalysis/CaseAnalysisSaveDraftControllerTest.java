package com.moonligh.caseanalysis.controller.caseanalysis;

import static org.junit.jupiter.api.Assertions.assertSame;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.moonligh.caseanalysis.domain.caseanalysis.req.SaveDraftReq;
import com.moonligh.caseanalysis.domain.caseanalysis.res.SessionDetailRes;
import com.moonligh.caseanalysis.service.caseanalysis.CaseAnalysisOrchestrator;
import com.moonligh.caseanalysis.service.caseanalysis.CaseAnalysisSaveDraftService;
import com.moonligh.caseanalysis.service.caseanalysis.quality.CaseAnalysisRuntimeVersion;
import com.moonligh.caseanalysis.service.caseanalysis.specialresearch.SpecialResearchService;
import org.junit.jupiter.api.Test;

class CaseAnalysisSaveDraftControllerTest {

    @Test
    void savesDraftWithoutCallingAnyStageRunner() {
        CaseAnalysisOrchestrator orchestrator = mock(CaseAnalysisOrchestrator.class);
        CaseAnalysisSaveDraftService saveDraftService = mock(CaseAnalysisSaveDraftService.class);
        CaseAnalysisCasesController controller = new CaseAnalysisCasesController(
                orchestrator,
                mock(SpecialResearchService.class),
                mock(CaseAnalysisRuntimeVersion.class),
                saveDraftService);
        SaveDraftReq req = new SaveDraftReq();
        req.setSessionId("sid");
        req.setStep(2);
        req.setExpectedRevision(3L);
        req.setActionId("draft-1");
        req.setPayload(java.util.Map.of());
        SessionDetailRes expected = new SessionDetailRes();
        when(orchestrator.detail("sid")).thenReturn(expected);

        SessionDetailRes actual = controller.saveDraft(req);

        assertSame(expected, actual);
        verify(saveDraftService).save(req);
        verify(orchestrator).detail("sid");
    }

    @Test
    void reAuditsP11ThroughDedicatedEndpointContract() {
        CaseAnalysisOrchestrator orchestrator = mock(CaseAnalysisOrchestrator.class);
        CaseAnalysisCasesController controller = new CaseAnalysisCasesController(
                orchestrator,
                mock(SpecialResearchService.class),
                mock(CaseAnalysisRuntimeVersion.class),
                mock(CaseAnalysisSaveDraftService.class));
        com.moonligh.caseanalysis.domain.caseanalysis.req.ResultsReAuditReq req =
                new com.moonligh.caseanalysis.domain.caseanalysis.req.ResultsReAuditReq();
        req.setSessionId("sid");
        req.setExpectedRevision(2L);
        req.setActionId("reaudit-1");
        SessionDetailRes expected = new SessionDetailRes();
        when(orchestrator.reAuditResults(req)).thenReturn(expected);

        SessionDetailRes actual = controller.resultsReAudit(req);

        assertSame(expected, actual);
        verify(orchestrator).reAuditResults(req);
    }
}
