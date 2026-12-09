package com.moonligh.caseanalysis.service.caseanalysis.agent;

import lombok.RequiredArgsConstructor;
import java.util.List;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

/**
 * 五成果③：法律意见 Agent 门面（P08）。
 */
@Component
@RequiredArgsConstructor
public class OpinionAgent {

    private final CaseAnalysisLlmRunner llmRunner;

    public String run(String userPayload) {
        return run(userPayload, null, null);
    }

    public String run(String userPayload, String causeCode, String causeName) {
        return run(userPayload, causeCode, causeName, List.of());
    }
    public String run(String userPayload, String causeCode, String causeName, List<String> overlays) {
        if (!StringUtils.hasText(userPayload)) {
            throw new IllegalArgumentException("法律意见入参不能为空");
        }
        try {
            return llmRunner.call("P08", causeCode, causeName, userPayload, overlays);
        } catch (RuntimeException e) {
            throw e;
        } catch (Exception e) {
            throw new IllegalStateException("法律意见 Agent 执行失败：" + e.getMessage(), e);
        }
    }
}
