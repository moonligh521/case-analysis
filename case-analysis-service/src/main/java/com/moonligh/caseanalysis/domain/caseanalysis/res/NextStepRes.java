package com.moonligh.caseanalysis.domain.caseanalysis.res;

import com.moonligh.caseanalysis.domain.caseanalysis.enums.CaseAnalysisNextStepAction;
import java.util.ArrayList;
import java.util.List;
import lombok.Data;

@Data
public class NextStepRes {

    private String sessionId;
    private Long revision;
    private String actionId;
    private CaseAnalysisNextStepAction action;
    private String runId;
    private String status;
    private String errorCode;
    private String errorMessage;
    private boolean idempotentReplay;
    private List<String> promptNodes = new ArrayList<>();
}
