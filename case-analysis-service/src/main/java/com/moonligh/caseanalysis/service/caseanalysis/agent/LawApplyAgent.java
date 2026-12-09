package com.moonligh.caseanalysis.service.caseanalysis.agent;

import lombok.RequiredArgsConstructor;
import java.util.List;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

/**
 * 五成果②：法律适用 Agent 门面（P07）。
 */
@Component
@RequiredArgsConstructor
public class LawApplyAgent {

    private final CaseAnalysisLlmRunner llmRunner;

    public String run(String userPayload) {
        return run(userPayload, null, null);
    }

    public String run(String userPayload, String causeCode, String causeName) {
        return run(userPayload, causeCode, causeName, List.of());
    }
    public String run(String userPayload, String causeCode, String causeName, List<String> overlays) {
        if (!StringUtils.hasText(userPayload)) {
            throw new IllegalArgumentException("法律适用入参不能为空");
        }
        try {
            // P07 只能消费 P04/P05 已冻结的命中快照，禁止生成阶段再次调用 MCP。
            return llmRunner.call("P07", causeCode, causeName, userPayload, overlays);
        } catch (RuntimeException e) {
            throw e;
        } catch (Exception e) {
            throw new IllegalStateException("法律适用 Agent 执行失败：" + e.getMessage(), e);
        }
    }
}
