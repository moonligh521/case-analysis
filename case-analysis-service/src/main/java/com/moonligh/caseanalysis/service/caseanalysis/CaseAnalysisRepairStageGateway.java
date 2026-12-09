package com.moonligh.caseanalysis.service.caseanalysis;

import com.moonligh.caseanalysis.domain.caseanalysis.model.CaseGuardResult;
import com.moonligh.caseanalysis.domain.caseanalysis.req.SyncRunReq;
import org.springframework.context.annotation.Lazy;
import org.springframework.stereotype.Component;

/** Internal repair-worker bridge; no HTTP controller or general orchestrator contract exposes stage runs. */
@Component
public class CaseAnalysisRepairStageGateway {
    private final CaseAnalysisOrchestratorImpl orchestrator;

    public CaseAnalysisRepairStageGateway(@Lazy CaseAnalysisOrchestratorImpl orchestrator) {
        this.orchestrator = orchestrator;
    }

    public void rebuildThroughP05(SyncRunReq req, String repairJobId) {
        orchestrator.runSyncFromRepair(req, repairJobId);
        orchestrator.runOrganizeFromRepair(req.getSessionId(), repairJobId);
        orchestrator.runDisputesFromRepair(req.getSessionId(), repairJobId);
    }

    public void regenerateResults(String sessionId, Integer tab, String repairJobId) {
        if (tab == null) {
            orchestrator.startResultsRunFromRepair(sessionId, repairJobId);
        } else {
            orchestrator.startRegenTabFromRepair(sessionId, tab, repairJobId);
        }
    }

    public CaseGuardResult audit(String sessionId, String repairJobId) {
        return orchestrator.runQualityAuditFromRepair(sessionId, repairJobId);
    }
}
