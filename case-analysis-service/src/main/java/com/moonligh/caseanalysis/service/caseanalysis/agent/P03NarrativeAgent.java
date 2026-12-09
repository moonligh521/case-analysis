package com.moonligh.caseanalysis.service.caseanalysis.agent;

import com.moonligh.caseanalysis.common.model.ModelCallOptions;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/** P03 叙述专用 Agent：不带案由工具。 */
@Component
@RequiredArgsConstructor
public class P03NarrativeAgent {

    private final CaseAnalysisLlmRunner llmRunner;

    public String run(String payload, ModelCallOptions options) {
        return llmRunner.call("P03", null, null, payload, options);
    }

    public String runCause(String payload, ModelCallOptions options) {
        return llmRunner.call("P03_CAUSE", null, null, payload, options);
    }
}
