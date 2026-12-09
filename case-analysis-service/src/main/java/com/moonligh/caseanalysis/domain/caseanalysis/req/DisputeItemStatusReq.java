package com.moonligh.caseanalysis.domain.caseanalysis.req;

import com.fasterxml.jackson.annotation.JsonAlias;
import jakarta.validation.constraints.NotBlank;
import lombok.Data;

/**
 * 单条争议焦点阐述状态轮询请求。
 */
@Data
public class DisputeItemStatusReq {

    /** 会话 id（亦可传 caseId） */
    @NotBlank(message = "sessionId 不能为空")
    @JsonAlias("caseId")
    private String sessionId;

    @NotBlank(message = "disputeId 不能为空")
    private String disputeId;

    /** 可选：校验与 regen 返回的 runId 一致 */
    private String runId;
}
