package com.moonligh.caseanalysis.service.caseanalysis.agent;

import com.moonligh.caseanalysis.service.caseanalysis.tool.CaseCauseTools;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

/**
 * 三阶段②：案情梳理 Agent 门面（P03）。
 */
@Component
@RequiredArgsConstructor
public class OrganizeCaseAgent {

    private final CaseAnalysisLlmRunner llmRunner;
    private final CaseCauseTools caseCauseTools;

    /** 调用梳理 Agent（含案由检索工具）。 */
    public String run(String userPayload) {
        if (!StringUtils.hasText(userPayload)) {
            throw new IllegalArgumentException("案情梳理入参不能为空");
        }
        try {
            return llmRunner.call("P03", null, null, userPayload, caseCauseTools);
        } catch (RuntimeException e) {
            throw e;
        } catch (Exception e) {
            throw new IllegalStateException("案情梳理 Agent 执行失败：" + e.getMessage(), e);
        }
    }
}
