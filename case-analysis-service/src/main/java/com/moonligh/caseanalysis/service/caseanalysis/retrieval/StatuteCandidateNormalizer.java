package com.moonligh.caseanalysis.service.caseanalysis.retrieval;

import com.moonligh.caseanalysis.domain.document.res.DocumentPanelItem;
import java.util.Locale;
import java.util.Set;
import org.springframework.util.StringUtils;

/** 精确取条结果必须同时通过标题、条号、正文、时效、施行日期与争点相关性校验。 */
public final class StatuteCandidateNormalizer {

    private StatuteCandidateNormalizer() {}

    public static String reasonCode(
            String expectedTitle,
            String expectedArticle,
            DocumentPanelItem item,
            String issueQuery) {
        if (item == null) {
            return "EXACT_LOOKUP_EMPTY";
        }
        if (!StringUtils.hasText(item.getName())) {
            return "NO_LAW_TITLE";
        }
        if (StringUtils.hasText(expectedTitle) && !titlesMatch(expectedTitle, item.getName())) {
            return "EXACT_TITLE_MISMATCH";
        }
        if (!StringUtils.hasText(item.getArticleNo())) {
            return "NO_ARTICLE_NUMBER";
        }
        if (StringUtils.hasText(expectedArticle) && !articlesMatch(expectedArticle, item.getArticleNo())) {
            return "EXACT_ARTICLE_MISMATCH";
        }
        if (!StringUtils.hasText(item.getContent()) || item.getContent().trim().length() < 40) {
            return "ARTICLE_CONTENT_EMPTY";
        }
        if (isInvalidTimeliness(item.getTimeliness(), item.getEffectiveness())
                || isInvalidImplementDate(item.getImplementDate(), item.getTimeliness())) {
            return "TIMELINESS_MISMATCH";
        }
        if (!relevant(item, issueQuery)) {
            return "LOW_RELEVANCE";
        }
        return null;
    }

    public static String idempotencyKey(String retrievalRunId, String lawName, String articleNo, String planId) {
        return safe(retrievalRunId) + "|" + normalizeName(lawName) + "|" + safe(articleNo) + "|" + safe(planId);
    }

    public static String normalizeName(String lawName) {
        return safe(lawName).replaceAll("\\s+", "").replace("《", "").replace("》", "");
    }

    static boolean titlesMatch(String expected, String actual) {
        String a = normalizeName(expected);
        String b = normalizeName(actual);
        return a.equals(b) || a.contains(b) || b.contains(a);
    }

    static boolean articlesMatch(String expected, String actual) {
        String e = digits(expected);
        String a = digits(actual);
        if (StringUtils.hasText(e) && StringUtils.hasText(a)) {
            return e.equals(a);
        }
        return safe(expected).equals(safe(actual));
    }

    private static boolean isInvalidTimeliness(String timeliness, String effectiveness) {
        String t = (timeliness == null ? "" : timeliness) + (effectiveness == null ? "" : effectiveness);
        String lower = t.toLowerCase(Locale.ROOT);
        return lower.contains("废止") || lower.contains("失效") || lower.contains("征求意见");
    }

    /** 施行日期缺失不阻断；明确未施行或与“现行有效”冲突时记 TIMELINESS_MISMATCH。 */
    static boolean isInvalidImplementDate(String implementDate, String timeliness) {
        if (!StringUtils.hasText(implementDate)) {
            return false;
        }
        String d = implementDate.trim();
        if (d.contains("未施行") || d.contains("尚未施行")) {
            return true;
        }
        java.time.LocalDate parsed = parseFlexibleDate(d);
        if (parsed == null) {
            return false;
        }
        String t = timeliness == null ? "" : timeliness;
        return parsed.isAfter(java.time.LocalDate.now()) && (t.contains("现行") || t.isEmpty());
    }

    private static java.time.LocalDate parseFlexibleDate(String raw) {
        String normalized = raw.replace('.', '-').replace('/', '-').replace("年", "-").replace("月", "-").replace("日", "");
        try {
            if (normalized.matches("\\d{4}-\\d{1,2}-\\d{1,2}")) {
                String[] p = normalized.split("-");
                return java.time.LocalDate.of(Integer.parseInt(p[0]), Integer.parseInt(p[1]), Integer.parseInt(p[2]));
            }
        } catch (Exception ignored) {
            return null;
        }
        return null;
    }

    private static boolean relevant(DocumentPanelItem item, String issueQuery) {
        if (!StringUtils.hasText(issueQuery)) {
            return true;
        }
        String haystack = (nullToEmpty(item.getName()) + " " + nullToEmpty(item.getContent())
                + " " + nullToEmpty(item.getTitle())).replaceAll("\\s+", "");
        Set<String> tokens = Set.of("合同", "买卖", "付款", "价款", "验收", "交付", "质保", "违约", "解除", "利息", "支付");
        boolean issueHasToken = false;
        int hits = 0;
        String issue = issueQuery == null ? "" : issueQuery;
        for (String token : tokens) {
            if (issue.contains(token) || related(issue, token)) {
                issueHasToken = true;
                if (haystack.contains(token) || related(haystack, token)) {
                    hits++;
                }
            }
        }
        return !issueHasToken || hits > 0;
    }

    private static boolean related(String text, String token) {
        if ("付款".equals(token) || "价款".equals(token) || "支付".equals(token)) {
            return text.contains("付款") || text.contains("价款") || text.contains("支付");
        }
        if ("买卖".equals(token)) {
            return text.contains("买受") || text.contains("出卖");
        }
        return false;
    }

    private static String digits(String value) {
        return value == null ? "" : value.replaceAll("\\D+", "");
    }

    private static String safe(String value) {
        return value == null ? "" : value.trim();
    }

    private static String nullToEmpty(String value) {
        return value == null ? "" : value;
    }
}
