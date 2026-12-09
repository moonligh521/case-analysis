package com.moonligh.caseanalysis.controller.caseanalysis;

import static org.junit.jupiter.api.Assertions.assertSame;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.moonligh.caseanalysis.domain.caseanalysis.enums.CaseAnalysisNextStepAction;
import com.moonligh.caseanalysis.domain.caseanalysis.req.NextStepReq;
import com.moonligh.caseanalysis.domain.caseanalysis.res.NextStepRes;
import com.moonligh.caseanalysis.service.caseanalysis.CaseAnalysisOrchestrator;
import com.moonligh.caseanalysis.service.caseanalysis.CaseAnalysisSaveDraftService;
import com.moonligh.caseanalysis.service.caseanalysis.quality.CaseAnalysisRuntimeVersion;
import com.moonligh.caseanalysis.service.caseanalysis.specialresearch.SpecialResearchService;
import org.junit.jupiter.api.Test;

class CaseAnalysisNextStepControllerTest {

    @Test
    void delegatesUnifiedNextStepRequest() {
        CaseAnalysisOrchestrator orchestrator = mock(CaseAnalysisOrchestrator.class);
        CaseAnalysisCasesController controller = new CaseAnalysisCasesController(
                orchestrator,
                mock(SpecialResearchService.class),
                mock(CaseAnalysisRuntimeVersion.class),
                mock(CaseAnalysisSaveDraftService.class));
        NextStepReq req = new NextStepReq();
        req.setSessionId("sid");
        req.setExpectedRevision(2L);
        req.setActionId("action-1");
        req.setAction(CaseAnalysisNextStepAction.STEP2_NEXT);
        NextStepRes expected = new NextStepRes();
        when(orchestrator.nextStep(req)).thenReturn(expected);

        NextStepRes actual = controller.nextStep(req);

        assertSame(expected, actual);
        verify(orchestrator).nextStep(req);
    }
}
