package com.moonligh.caseanalysis.service.caseanalysis.agent;

import com.moonligh.caseanalysis.common.model.ModelCallOptions;
import com.moonligh.caseanalysis.service.caseanalysis.extend.P10ModelPolicy;
import java.time.Duration;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

/**
 * 五成果⑤：延展分析 Agent 门面（P10）。
 * <p>硬超时默认 55s；首包超时由 {@link CaseAnalysisLlmRunner} + {@link P10ModelPolicy} 触发单次 failover。
 */
@Component
@RequiredArgsConstructor
public class ExtendAnalysisAgent {

    private final CaseAnalysisLlmRunner llmRunner;
    @Autowired(required = false)
    private P10ModelPolicy p10ModelPolicy;

    public String run(String userPayload) {
        return run(userPayload, null, null);
    }

    public String run(String userPayload, String causeCode, String causeName) {
        return run(userPayload, causeCode, causeName, List.of());
    }

    public String run(String userPayload, String causeCode, String causeName, List<String> overlays) {
        if (!StringUtils.hasText(userPayload)) {
            throw new IllegalArgumentException("延展分析入参不能为空");
        }
        long hardMs = p10ModelPolicy == null ? 55_000L : Math.max(5_000L, p10ModelPolicy.getHardTimeoutMs());
        ModelCallOptions options = ModelCallOptions.of(Duration.ofMillis(hardMs), null);
        try {
            return llmRunner.call("P10", causeCode, causeName, userPayload, options, overlays);
        } catch (RuntimeException e) {
            throw e;
        } catch (Exception e) {
            throw new IllegalStateException("延展分析 Agent 执行失败：" + e.getMessage(), e);
        }
    }
}
