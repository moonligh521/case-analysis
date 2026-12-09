package com.moonligh.caseanalysis.domain.caseanalysis.req;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import java.util.LinkedHashMap;
import java.util.Map;
import lombok.Data;

/** Saves editable state for one workbench step without running a pipeline stage. */
@Data
public class SaveDraftReq extends RevisionedActionReq {

    @NotNull
    @Min(1)
    @Max(3)
    private Integer step;

    @NotNull
    private Map<String, Object> payload = new LinkedHashMap<>();
}
