package com.moonligh.caseanalysis.service.caseanalysis.retrieval;

import com.moonligh.caseanalysis.domain.caseanalysis.model.LegalRetrievalPlan;
import java.util.List;
import java.util.Locale;
import java.util.regex.Pattern;
import org.springframework.util.StringUtils;

/** 防止无效或超长计划在进入 MCP 前扩散为不可解释的第三方调用。 */
public final class LegalRetrievalPlanValidator {
    private static final int STATUTE_QUERY_MAX = 240;
    private static final int CASE_QUERY_MAX = 600;
    private static final int STATUTE_KEYWORD_MAX = 8;
    private static final Pattern ARTICLE_NO = Pattern.compile("第\\s*\\d+\\s*条|第[一二三四五六七八九十百千零]+条");
    private static final String[] CONCLUSION_WORDS = {"胜诉", "败诉", "应当支持", "判决支持", "必然胜诉", "法官倾向"};

    private LegalRetrievalPlanValidator() {}

    public static void validate(LegalRetrievalPlan plan) {
        validate(plan, null);
    }

    /** 超长 query 先截断再校验，避免把整个 P04 打成 500。 */
    public static void capToBudget(LegalRetrievalPlan plan) {
        if (plan == null) {
            return;
        }
        plan.setStatuteQuery(capKeywords(clip(plan.getStatuteQuery(), STATUTE_QUERY_MAX), STATUTE_KEYWORD_MAX));
        plan.setCaseQuery(clip(plan.getCaseQuery(), CASE_QUERY_MAX));
        if (length(plan.getLegalQuestion()) > 180) {
            plan.setLegalQuestion(clip(plan.getLegalQuestion(), 180));
        }
    }

    public static void validate(LegalRetrievalPlan plan, List<String> allowedFactIds) {
        if (plan == null || !StringUtils.hasText(plan.getIssueId())) {
            throw new IllegalArgumentException("检索计划缺少争点 ID");
        }
        if (!StringUtils.hasText(plan.getStatuteQuery()) && !StringUtils.hasText(plan.getCaseQuery())) {
            throw new IllegalArgumentException("检索计划缺少法规和类案 query");
        }
        if (length(plan.getStatuteQuery()) > STATUTE_QUERY_MAX || length(plan.getCaseQuery()) > CASE_QUERY_MAX) {
            throw new IllegalArgumentException("检索计划 query 超出预算");
        }
        if (keywordCount(plan.getStatuteQuery()) > STATUTE_KEYWORD_MAX) {
            throw new IllegalArgumentException("法规 query 关键词超过 8 个");
        }
        if (ARTICLE_NO.matcher(nullToEmpty(plan.getStatuteQuery())).find()
                || ARTICLE_NO.matcher(nullToEmpty(plan.getLegalQuestion())).find()) {
            throw new IllegalArgumentException("检索计划禁止写入条号");
        }
        String question = nullToEmpty(plan.getLegalQuestion()).toLowerCase(Locale.ROOT);
        for (String word : CONCLUSION_WORDS) {
            if (question.contains(word)) {
                throw new IllegalArgumentException("检索计划禁止输出结论词");
            }
        }
        if (allowedFactIds != null && plan.getFactRefs() != null) {
            for (String ref : plan.getFactRefs()) {
                if (StringUtils.hasText(ref) && !allowedFactIds.contains(ref)) {
                    throw new IllegalArgumentException("检索计划事实 ID 不存在：" + ref);
                }
            }
        }
    }

    private static String clip(String value, int max) {
        if (!StringUtils.hasText(value) || max <= 0) {
            return value == null ? "" : value.trim();
        }
        String t = value.trim();
        if (t.length() <= max) {
            return t;
        }
        int cut = t.lastIndexOf(' ', max);
        if (cut < max / 2) {
            cut = max;
        }
        return t.substring(0, cut).trim();
    }

    private static String capKeywords(String query, int max) {
        if (!StringUtils.hasText(query) || max <= 0) {
            return query == null ? "" : query.trim();
        }
        String[] parts = query.trim().split("\\s+");
        if (parts.length <= max) {
            return query.trim();
        }
        return String.join(" ", java.util.Arrays.copyOf(parts, max));
    }

    private static int keywordCount(String query) {
        if (!StringUtils.hasText(query)) {
            return 0;
        }
        return query.trim().split("\\s+").length;
    }

    private static int length(String value) {
        return value == null ? 0 : value.trim().length();
    }

    private static String nullToEmpty(String value) {
        return value == null ? "" : value;
    }
}
