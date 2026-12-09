package com.moonligh.caseanalysis.domain.caseanalysis.req;

import com.moonligh.caseanalysis.domain.caseanalysis.enums.CaseAnalysisNextStepAction;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import lombok.Data;

@Data
public class NextStepReq extends RevisionedActionReq {

    @NotNull
    private CaseAnalysisNextStepAction action;
}
