package com.moonligh.caseanalysis.domain.caseanalysis.req;

import jakarta.validation.constraints.NotBlank;
import lombok.Data;
import lombok.EqualsAndHashCode;

@Data
@EqualsAndHashCode(callSuper = true)
public class OcrRevisionConfirmReq extends RevisionedActionReq {
    @NotBlank private String attachmentId;
    private String confirmedText;
    private String reviewerId;
    private String fileRelevance;
    private String materialVersion;
}
