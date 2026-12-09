package com.moonligh.caseanalysis.service.document;

import com.moonligh.caseanalysis.domain.document.req.PolishPromptReq;
import com.moonligh.caseanalysis.domain.document.res.PolishPromptRes;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

/** 起草润色端口。完整实现在文书起草服务，这里只保留案情分析启动所需的接口。 */
public interface PromptPolishService {

    PolishPromptRes polish(PolishPromptReq req);

    SseEmitter polishStream(PolishPromptReq req);
}
