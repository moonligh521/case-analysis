package com.moonligh.caseanalysis.service.caseanalysis.agent;

import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

/**
 * 三阶段①：同步案情 Agent 门面（P02）。
 */
@Component
@RequiredArgsConstructor
public class SyncCaseAgent {

    private final CaseAnalysisLlmRunner llmRunner;

    /** 调用同步 Agent，返回助手文本（期望 JSON）。 */
    public String run(String userPayload) {
        if (!StringUtils.hasText(userPayload)) {
            throw new IllegalArgumentException("同步案情入参不能为空");
        }
        try {
            return llmRunner.call("P02", null, null, userPayload);
        } catch (RuntimeException e) {
            throw e;
        } catch (Exception e) {
            throw new IllegalStateException("同步案情 Agent 执行失败：" + e.getMessage(), e);
        }
    }
}
