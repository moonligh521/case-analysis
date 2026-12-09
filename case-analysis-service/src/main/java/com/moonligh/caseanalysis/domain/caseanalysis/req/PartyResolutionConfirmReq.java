package com.moonligh.caseanalysis.domain.caseanalysis.req;

import jakarta.validation.constraints.NotBlank;
import java.util.ArrayList;
import java.util.List;
import lombok.Data;

@Data
public class PartyResolutionConfirmReq extends RevisionedActionReq {
    @NotBlank
    private String partyId;
    private List<String> aliases = new ArrayList<>();
    private String unifiedSocialCreditCode;
    /** CONTRACT_PARTY | PROJECT_PARTY | ACTUAL_PERFORMER | AFFILIATE | UNKNOWN */
    private String relation;
    /** PROVEN | PENDING_VERIFY | REJECTED；确认接口默认 PROVEN */
    private String status;
    private List<String> evidenceIds = new ArrayList<>();
    private String note;
    private String confirmedBy;
}
