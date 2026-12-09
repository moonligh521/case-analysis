package com.moonligh.caseanalysis.service.caseanalysis.agent;

import lombok.RequiredArgsConstructor;
import java.util.List;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

/**
 * 三阶段③：争议焦点 Agent 门面（P04 生成 + P05 阐述）。
 */
@Component
@RequiredArgsConstructor
public class DisputeFocusAgent {

    private final CaseAnalysisLlmRunner llmRunner;

    /** P04：只产出 disputes 的 id/title/factBasis/retrievalQuery（展示主题，非 MCP query；elaboration 可空）。 */
    public String generateFocus(String userPayload, String causeCode, String causeName) {
        return generateFocus(userPayload, causeCode, causeName, List.of());
    }
    public String generateFocus(String userPayload, String causeCode, String causeName, List<String> overlays) {
        if (!StringUtils.hasText(userPayload)) {
            throw new IllegalArgumentException("争议焦点入参不能为空");
        }
        try {
            return llmRunner.call("P04", causeCode, causeName, userPayload, overlays);
        } catch (RuntimeException e) {
            throw e;
        } catch (Exception e) {
            throw new IllegalStateException("争议焦点生成 Agent 执行失败：" + e.getMessage(), e);
        }
    }

    /** P05：结合检索命中产出完整 elaboration。 */
    public String elaborateFocus(String userPayload, String causeCode, String causeName) {
        return elaborateFocus(userPayload, causeCode, causeName, List.of());
    }
    public String elaborateFocus(String userPayload, String causeCode, String causeName, List<String> overlays) {
        if (!StringUtils.hasText(userPayload)) {
            throw new IllegalArgumentException("争议分析入参不能为空");
        }
        try {
            return llmRunner.call("P05", causeCode, causeName, userPayload, overlays);
        } catch (RuntimeException e) {
            throw e;
        } catch (Exception e) {
            throw new IllegalStateException("争议分析 Agent 执行失败：" + e.getMessage(), e);
        }
    }
}
