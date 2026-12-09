package com.moonligh.caseanalysis.domain.caseanalysis.req;

import jakarta.validation.constraints.NotBlank;
import java.util.ArrayList;
import java.util.List;
import lombok.Data;

@Data
public class FactLedgerResolveConflictReq extends RevisionedActionReq {
    @NotBlank
    private String factId;
    /** ACCEPTED | REJECTED | UNRESOLVED */
    @NotBlank
    private String resolution;
    private List<String> evidenceIds = new ArrayList<>();
    private String note;
    private String resolvedBy;
}
