package com.moonligh.caseanalysis.domain.caseanalysis.req;

import com.fasterxml.jackson.annotation.JsonAlias;
import com.moonligh.caseanalysis.domain.caseanalysis.model.CaseOrganizeSnapshot;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import lombok.Data;

/**
 * 保存案情梳理快照请求。
 */
@Data
public class OrganizeSaveReq extends RevisionedActionReq {

    /** 梳理快照 */
    @NotNull(message = "snapshot 不能为空")
    private CaseOrganizeSnapshot snapshot;
}
