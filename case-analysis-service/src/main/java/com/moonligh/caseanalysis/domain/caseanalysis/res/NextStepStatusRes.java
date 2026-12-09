package com.moonligh.caseanalysis.domain.caseanalysis.res;

import lombok.Data;

/** STEP 轮询轻量状态，避免拉全量 session detail。 */
@Data
public class NextStepStatusRes {
    private String sessionId;
    private Integer step;
    private Integer status;
    private String errorMessage;
    private String blockedCode;
    private String executionStatus;
    private String nextStepActionId;
    private String nextStepAction;
    private String nextStepActionStatus;
    private String nextStepRunId;
    private String businessStatus;
}
