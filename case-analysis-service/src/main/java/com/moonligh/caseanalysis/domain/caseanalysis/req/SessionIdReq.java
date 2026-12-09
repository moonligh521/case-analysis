package com.moonligh.caseanalysis.domain.caseanalysis.req;

import com.fasterxml.jackson.annotation.JsonAlias;
import jakarta.validation.constraints.NotBlank;
import lombok.Data;

/**
 * 仅含 sessionId 的请求（detail / delete 等复用）。
 * V2 门面下 sessionId ≡ caseId，两者均可读入。
 */
@Data
public class SessionIdReq {

    /** 会话 id（亦可传 caseId） */
    @NotBlank(message = "sessionId 不能为空")
    @JsonAlias("caseId")
    private String sessionId;
}
