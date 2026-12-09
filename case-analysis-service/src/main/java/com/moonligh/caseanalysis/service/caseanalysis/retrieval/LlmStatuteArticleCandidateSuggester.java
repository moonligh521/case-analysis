package com.moonligh.caseanalysis.service.caseanalysis.retrieval;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.moonligh.caseanalysis.service.caseanalysis.agent.CaseAnalysisLlmRunner;
import java.util.ArrayList;
import java.util.List;
import org.springframework.boot.autoconfigure.condition.ConditionalOnBean;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

/**
 * 同步猜条号已禁用（根治路径默认关闭）。
 * 仅当 {@code legal-ai.p04.llm-article-suggest-enabled=true} 时注册，供旧路径/专项研究兼容。
 */
@Component
@ConditionalOnBean(CaseAnalysisLlmRunner.class)
@org.springframework.boot.autoconfigure.condition.ConditionalOnProperty(
        prefix = "legal-ai.p04",
        name = "llm-article-suggest-enabled",
        havingValue = "true")
public class LlmStatuteArticleCandidateSuggester implements StatuteArticleCandidateSuggester {

    private static final String SYSTEM = """
            只输出 JSON 数组，元素为 {"lawName":"...","articleNo":"第N条"}。
            候选必须是待验证提示，禁止当作已适用法条，禁止输出结论。
            """;

    private final CaseAnalysisLlmRunner llmRunner;
    private final ObjectMapper objectMapper = new ObjectMapper();

    public LlmStatuteArticleCandidateSuggester(CaseAnalysisLlmRunner llmRunner) {
        this.llmRunner = llmRunner;
    }

    @Override
    public List<Candidate> suggest(String lawName, String issueQuery, String issueTitle) {
        try {
            String raw = llmRunner.call("P04", null, null, SYSTEM
                    + "\n法规名：" + nullToEmpty(lawName)
                    + "\n争点：" + nullToEmpty(issueTitle)
                    + "\nquery：" + nullToEmpty(issueQuery));
            int start = raw.indexOf('[');
            int end = raw.lastIndexOf(']');
            if (start < 0 || end <= start) {
                return List.of();
            }
            JsonNode arr = objectMapper.readTree(raw.substring(start, end + 1));
            List<Candidate> out = new ArrayList<>();
            for (JsonNode n : arr) {
                if (n == null) continue;
                String name = n.path("lawName").asText("");
                String article = n.path("articleNo").asText("");
                if (StringUtils.hasText(article)) {
                    out.add(new Candidate(StringUtils.hasText(name) ? name : lawName, article));
                }
            }
            return out;
        } catch (Exception e) {
            return List.of();
        }
    }

    private static String nullToEmpty(String v) {
        return v == null ? "" : v;
    }
}
