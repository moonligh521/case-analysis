package com.moonligh.caseanalysis.service.document;

import com.moonligh.caseanalysis.domain.document.req.PolishPromptReq;
import com.moonligh.caseanalysis.domain.document.res.PolishPromptRes;
import org.springframework.stereotype.Service;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

/**
 * 案情分析不包含文书起草模块。附件摘录原样返回，避免启动时缺少润色实现。
 */
@Service
public class PromptPolishServiceImpl implements PromptPolishService {

    @Override
    public PolishPromptRes polish(PolishPromptReq req) {
        PolishPromptRes res = new PolishPromptRes();
        res.setPolishedText(req == null ? null : req.getText());
        return res;
    }

    @Override
    public SseEmitter polishStream(PolishPromptReq req) {
        SseEmitter emitter = new SseEmitter();
        try {
            emitter.send(req == null || req.getText() == null ? "" : req.getText());
            emitter.complete();
        } catch (Exception ex) {
            emitter.completeWithError(ex);
        }
        return emitter;
    }
}
