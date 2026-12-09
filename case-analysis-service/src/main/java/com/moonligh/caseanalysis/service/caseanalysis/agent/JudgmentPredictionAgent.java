package com.moonligh.caseanalysis.service.caseanalysis.agent;

import lombok.RequiredArgsConstructor;
import java.util.List;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

/**
 * 五成果①：裁判预测 Agent 门面（P06）。
 */
@Component
@RequiredArgsConstructor
public class JudgmentPredictionAgent {

    private final CaseAnalysisLlmRunner llmRunner;

    public String run(String userPayload) {
        return run(userPayload, null, null);
    }

    public String run(String userPayload, String causeCode, String causeName) {
        return run(userPayload, causeCode, causeName, List.of());
    }
    public String run(String userPayload, String causeCode, String causeName, List<String> overlays) {
        if (!StringUtils.hasText(userPayload)) {
            throw new IllegalArgumentException("裁判预测入参不能为空");
        }
        try {
            return llmRunner.call("P06", causeCode, causeName, userPayload, overlays);
        } catch (RuntimeException e) {
            throw e;
        } catch (Exception e) {
            throw new IllegalStateException("裁判预测 Agent 执行失败：" + e.getMessage(), e);
        }
    }
}
