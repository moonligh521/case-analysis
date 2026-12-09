package com.moonligh.caseanalysis.service.caseanalysis;

import com.moonligh.caseanalysis.domain.caseanalysis.enums.CaseAnalysisNextStepAction;

@FunctionalInterface
public interface CaseAnalysisNextStepActionExecutor {

    CaseAnalysisNextStepExecution execute(
            String sessionId,
            CaseAnalysisNextStepAction action,
            String actionId,
            String runId) throws Exception;
}
