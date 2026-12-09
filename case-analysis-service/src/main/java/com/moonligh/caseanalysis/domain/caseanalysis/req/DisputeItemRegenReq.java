package com.moonligh.caseanalysis.domain.caseanalysis.req;

import com.fasterxml.jackson.annotation.JsonAlias;
import jakarta.validation.constraints.NotBlank;
import lombok.Data;

/**
 * 单条争议焦点阐述重生成请求。
 */
@Data
public class DisputeItemRegenReq extends RevisionedActionReq {

    @NotBlank(message = "disputeId 不能为空")
    private String disputeId;

    /** 可选：重生前更新标题 */
    private String title;
}
