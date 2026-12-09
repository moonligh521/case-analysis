package com.moonligh.caseanalysis.domain.caseanalysis.req;

import jakarta.validation.constraints.NotBlank;
import lombok.Data;

@Data
public class PartyResolutionRejectReq extends RevisionedActionReq {
    @NotBlank
    private String partyId;
    private String note;
    private String confirmedBy;
}
