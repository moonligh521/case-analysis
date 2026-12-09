package com.moonligh.caseanalysis.domain.caseanalysis.req;

import jakarta.validation.constraints.NotBlank;
import lombok.Data;
import lombok.EqualsAndHashCode;

@Data
@EqualsAndHashCode(callSuper = true)
public class OcrRevisionSaveReq extends RevisionedActionReq {
    @NotBlank private String attachmentId;
    @NotBlank private String confirmedText;
    private String reviewerId;
}
