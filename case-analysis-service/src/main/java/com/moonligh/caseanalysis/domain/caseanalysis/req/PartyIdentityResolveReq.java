package com.moonligh.caseanalysis.domain.caseanalysis.req;

import jakarta.validation.constraints.NotBlank;
import java.util.ArrayList;
import java.util.List;
import lombok.Data;

/** 主体同一性人工核验动作。 */
@Data
public class PartyIdentityResolveReq extends RevisionedActionReq {
    @NotBlank
    private String taskId;
    /**
     * VERIFY_SAME | VERIFY_DIFFERENT | NOT_RELATED | REQUEST_EVIDENCE
     */
    @NotBlank
    private String action;
    private String operator;
    private String reason;
    private List<String> evidenceIds = new ArrayList<>();
    /** 可选页码/附件定位说明 */
    private String evidenceLocator;
}
