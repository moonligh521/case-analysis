package com.moonligh.caseanalysis.domain.caseanalysis.req;

import com.fasterxml.jackson.annotation.JsonAlias;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import lombok.Data;

/**
 * 单 Tab 重生成请求。
 */
@Data
public class ResultsRegenReq extends RevisionedActionReq {

    /** 成果 Tab 数字码：1 judgment / 2 law / 3 opinion / 4 evidence / 5 extend */
    @NotNull(message = "tab 不能为空")
    private Integer tab;
}
