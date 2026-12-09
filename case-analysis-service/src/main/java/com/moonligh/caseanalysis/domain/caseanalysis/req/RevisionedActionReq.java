package com.moonligh.caseanalysis.domain.caseanalysis.req;

import com.fasterxml.jackson.annotation.JsonAlias;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import lombok.Data;

/** Shared optimistic-concurrency and idempotency contract for case-analysis writes. */
@Data
public abstract class RevisionedActionReq {
    @NotBlank(message = "sessionId 不能为空")
    @JsonAlias("caseId")
    private String sessionId;

    @NotNull(message = "expectedRevision 不能为空")
    private Long expectedRevision;

    @NotBlank(message = "actionId 不能为空")
    private String actionId;
}
