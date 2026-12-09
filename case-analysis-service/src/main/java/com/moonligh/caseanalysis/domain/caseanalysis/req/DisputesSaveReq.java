package com.moonligh.caseanalysis.domain.caseanalysis.req;

import com.fasterxml.jackson.annotation.JsonAlias;
import com.moonligh.caseanalysis.domain.caseanalysis.model.CaseDisputeItem;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import java.util.List;
import lombok.Data;

/**
 * 保存争议焦点列表请求。
 */
@Data
public class DisputesSaveReq extends RevisionedActionReq {

    /** 焦点列表 */
    @NotEmpty(message = "disputes 不能为空")
    private List<CaseDisputeItem> disputes;
}
