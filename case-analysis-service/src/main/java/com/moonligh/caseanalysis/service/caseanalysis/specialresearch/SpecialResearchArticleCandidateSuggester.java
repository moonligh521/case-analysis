package com.moonligh.caseanalysis.service.caseanalysis.specialresearch;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.moonligh.caseanalysis.service.caseanalysis.agent.CaseAnalysisLlmRunner;
import com.moonligh.caseanalysis.service.caseanalysis.retrieval.StatuteArticleCandidateSuggester;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Pattern;
import org.springframework.boot.autoconfigure.condition.ConditionalOnBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

/**
 * 专项研究猜条号（≤3，先校验格式再取精确条文）。
 * 默认关闭；仅 {@code legal-ai.p04.special-research-article-suggest-enabled=true} 时启用。
 */
@Component
@ConditionalOnBean(CaseAnalysisLlmRunner.class)
@ConditionalOnProperty(
        prefix = "legal-ai.p04",
        name = "special-research-article-suggest-enabled",
        havingValue = "true")
public class SpecialResearchArticleCandidateSuggester implements StatuteArticleCandidateSuggester {

    public static final String NODE_CODE = "SPECIAL_RESEARCH_ARTICLE_SUGGEST";
    private static final Pattern ARTICLE_NO = Pattern.compile("^第\\d+条");

    private static final String SYSTEM = """
            只输出 JSON 数组，元素为 {"lawName":"...","articleNo":"第N条"}。
            最多 3 个候选；禁止当作已适用法条，禁止输出结论。
            """;

    private final CaseAnalysisLlmRunner llmRunner;
    private final ObjectMapper objectMapper = new ObjectMapper();

    public SpecialResearchArticleCandidateSuggester(CaseAnalysisLlmRunner llmRunner) {
        this.llmRunner = llmRunner;
    }

    @Override
    public List<Candidate> suggest(String lawName, String issueQuery, String issueTitle) {
        try {
            String raw = llmRunner.call(NODE_CODE, null, null, SYSTEM
                    + "\n法规名：" + nullToEmpty(lawName)
                    + "\n争点：" + nullToEmpty(issueTitle)
                    + "\nquery：" + nullToEmpty(issueQuery));
            int start = raw.indexOf('[');
            int end = raw.lastIndexOf(']');
            if (start < 0 || end <= start) {
                return List.of();
            }
            JsonNode arr = objectMapper.readTree(raw.substring(start, end + 1));
            Set<String> seen = new LinkedHashSet<>();
            List<Candidate> out = new ArrayList<>();
            for (JsonNode n : arr) {
                if (n == null || out.size() >= 3) {
                    break;
                }
                String name = n.path("lawName").asText("");
                String article = n.path("articleNo").asText("");
                if (!StringUtils.hasText(article) || !ARTICLE_NO.matcher(article.trim()).find()) {
                    continue;
                }
                String resolvedName = StringUtils.hasText(name) ? name : lawName;
                String key = (resolvedName + "|" + article).toLowerCase(Locale.ROOT);
                if (!seen.add(key)) {
                    continue;
                }
                out.add(new Candidate(resolvedName, article));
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
