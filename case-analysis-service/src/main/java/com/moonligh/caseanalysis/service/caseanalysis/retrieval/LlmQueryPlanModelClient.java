package com.moonligh.caseanalysis.service.caseanalysis.retrieval;

import com.moonligh.caseanalysis.service.caseanalysis.agent.CaseAnalysisLlmRunner;
import org.springframework.boot.autoconfigure.condition.ConditionalOnBean;
import org.springframework.stereotype.Component;

/** 用案情分析 LLM 网关实现受限检索意图修订；无网关时工厂走规则恢复。 */
@Component
@ConditionalOnBean(CaseAnalysisLlmRunner.class)
public class LlmQueryPlanModelClient implements QueryPlanModelClient {

    private final CaseAnalysisLlmRunner llmRunner;

    public LlmQueryPlanModelClient(CaseAnalysisLlmRunner llmRunner) {
        this.llmRunner = llmRunner;
    }

    @Override
    public String complete(String systemPrompt, String userPayload) {
        return llmRunner.call("P04", null, null, systemPrompt + "\n\n" + userPayload);
    }
}
