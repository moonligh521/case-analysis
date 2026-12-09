package com.moonligh.caseanalysis.service.caseanalysis.agent;

import lombok.RequiredArgsConstructor;
import java.util.List;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

/**
 * 质检监测（P11）：对照检索命中净化法条/案号引用。
 */
@Component
@RequiredArgsConstructor
public class QualityGuardAgent {

    private final CaseAnalysisLlmRunner llmRunner;

    public String run(String userPayload) {
        return run(userPayload, null, null);
    }

    public String run(String userPayload, String causeCode, String causeName) {
        return run(userPayload, causeCode, causeName, List.of());
    }
    public String run(String userPayload, String causeCode, String causeName, List<String> overlays) {
        if (!StringUtils.hasText(userPayload)) {
            throw new IllegalArgumentException("质检入参不能为空");
        }
        try {
            return llmRunner.call("P11", causeCode, causeName, userPayload, overlays);
        } catch (RuntimeException e) {
            throw e;
        } catch (Exception e) {
            throw new IllegalStateException("质检 Agent 执行失败：" + e.getMessage(), e);
        }
    }
}
