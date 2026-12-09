package com.moonligh.caseanalysis.domain.caseanalysis.req;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import lombok.Data;

@Data
public class EvalRunReq {
    @NotBlank
    private String sessionId;
    @NotNull
    private Long runId;
}
