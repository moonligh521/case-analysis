package com.moonligh.caseanalysis.domain.caseanalysis.req;

import jakarta.validation.constraints.NotBlank;
import lombok.Data;
import lombok.EqualsAndHashCode;

@Data
@EqualsAndHashCode(callSuper = true)
public class OcrReviewDecisionReq extends RevisionedActionReq {
    @NotBlank private String taskId;
    @NotBlank private String status;
    private String confirmedValue;
    private String reviewerId;
}
