package com.moonligh.caseanalysis.domain.caseanalysis.req;

import jakarta.validation.constraints.NotBlank;
import lombok.Data;
import lombok.EqualsAndHashCode;

/** Read-only lookup for one persisted case-analysis export job. */
@Data
@EqualsAndHashCode(callSuper = true)
public class ExportStatusReq extends SessionIdReq {
    @NotBlank(message = "exportId 不能为空")
    private String exportId;
}
