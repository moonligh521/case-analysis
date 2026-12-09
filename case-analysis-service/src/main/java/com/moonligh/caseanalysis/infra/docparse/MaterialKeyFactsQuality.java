package com.moonligh.caseanalysis.infra.docparse;

import com.fasterxml.jackson.databind.JsonNode;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.springframework.util.StringUtils;

/**
 * 关键信息卡「薄卡」判定与确认稿主题摘要（供整理终态门禁 / Sync digest 回退）。
 */
public final class MaterialKeyFactsQuality {

    private static final Pattern TITLE_ONLY = Pattern.compile(
            "^【证据：[^】]*｜关键信息】\\s*$");
    private static final Pattern MONEY = Pattern.compile(
            "¥?\\s*[0-9]{1,3}(?:,[0-9]{3})+(?:\\.[0-9]+)?\\s*元|[0-9]{4,7}(?:\\.[0-9]+)?\\s*元|价款|付款|支付|金额|合计");
    private static final Pattern DATE = Pattern.compile(
            "20\\d{2}\\s*年\\s*\\d{1,2}\\s*月\\s*\\d{1,2}\\s*日|20\\d{2}[-/]\\d{1,2}[-/]\\d{1,2}");
    private static final Pattern PARTY = Pattern.compile(
            "甲\\s*方|乙\\s*方|验收单位|供货单位|施工单位|我方|对方");
    private static final Pattern PAGE_MARK = Pattern.compile(
            "【附件：[^\n】]+｜第\\s*\\d+\\s*/\\s*\\d+\\s*页】");

    private MaterialKeyFactsQuality() {}

    public static boolean isThinCompact(String compactText, int minChars) {
        if (!StringUtils.hasText(compactText)) {
            return true;
        }
        String t = compactText.trim();
        if (TITLE_ONLY.matcher(t).matches()) {
            return true;
        }
        String withoutTitle = t.replaceFirst("^【证据：[^】]*｜关键信息】\\s*", "").trim();
        if (!StringUtils.hasText(withoutTitle)) {
            return true;
        }
        // 有实质段落（主体/金额/日期标记或足够正文）即非薄卡；勿用总长 80 误杀短要素卡。
        int substanceFloor = Math.max(20, Math.min(40, minChars / 2));
        if (withoutTitle.length() >= substanceFloor) {
            return false;
        }
        return !(withoutTitle.contains("【主体】")
                || withoutTitle.contains("【交易")
                || withoutTitle.contains("元")
                || withoutTitle.contains("甲方")
                || withoutTitle.contains("乙方")
                || MONEY.matcher(withoutTitle).find()
                || DATE.matcher(withoutTitle).find());
    }

    public static boolean isThinFacts(JsonNode facts) {
        if (facts == null || !facts.isObject()) {
            return true;
        }
        boolean hasParties = !isEmptyArray(facts.path("parties"));
        boolean hasMoney = false;
        JsonNode tx = facts.path("transaction");
        if (tx != null && tx.isObject()) {
            hasMoney = !isEmptyArray(tx.path("contractAmounts"))
                    || !isEmptyArray(tx.path("paymentTerms"));
        }
        boolean hasEvents = !isEmptyArray(facts.path("events"));
        boolean hasDispute = !isEmptyArray(facts.path("disputeFacts"));
        return !(hasParties || hasMoney || hasEvents || hasDispute);
    }

    /**
     * 从确认稿抽取金额/日期/主体相关片段，总长不超过 maxChars。
     */
    public static String buildConfirmedExcerpt(String confirmedText, String fileName, int maxChars) {
        int cap = Math.max(500, maxChars);
        String text = confirmedText == null ? "" : confirmedText.trim();
        if (!StringUtils.hasText(text)) {
            return "【证据：" + safeName(fileName) + "｜确认稿摘要】（无确认原文）";
        }
        StringBuilder header = new StringBuilder("【证据：")
                .append(safeName(fileName))
                .append("｜确认稿摘要】\n");
        int budget = Math.max(200, cap - header.length());

        List<String> blocks = splitPreferPages(text);
        Set<String> seen = new LinkedHashSet<>();
        StringBuilder body = new StringBuilder();
        for (String block : blocks) {
            if (!StringUtils.hasText(block)) {
                continue;
            }
            if (!(MONEY.matcher(block).find()
                    || DATE.matcher(block).find()
                    || PARTY.matcher(block).find())) {
                continue;
            }
            String snip = trimSnippet(block, 480);
            if (!seen.add(snip)) {
                continue;
            }
            if (body.length() + snip.length() + 1 > budget) {
                if (body.length() == 0) {
                    body.append(snip, 0, Math.min(snip.length(), budget));
                }
                break;
            }
            if (body.length() > 0) {
                body.append('\n');
            }
            body.append(snip);
        }
        if (body.length() == 0) {
            int head = Math.min(1000, text.length());
            int tailStart = Math.max(head, text.length() - 1000);
            body.append(text, 0, head);
            if (tailStart > head) {
                body.append("\n…\n").append(text, tailStart, text.length());
            }
            if (body.length() > budget) {
                body.setLength(budget);
            }
        }
        return header.append(body).toString();
    }

    private static List<String> splitPreferPages(String text) {
        List<String> out = new ArrayList<>();
        Matcher m = PAGE_MARK.matcher(text);
        List<Integer> starts = new ArrayList<>();
        while (m.find()) {
            starts.add(m.start());
        }
        if (starts.isEmpty()) {
            out.add(text);
            return out;
        }
        for (int i = 0; i < starts.size(); i++) {
            int from = starts.get(i);
            int to = i + 1 < starts.size() ? starts.get(i + 1) : text.length();
            out.add(text.substring(from, to).trim());
        }
        return out;
    }

    private static String trimSnippet(String block, int max) {
        String t = block.trim().replaceAll("\\s+", " ");
        if (t.length() <= max) {
            return t;
        }
        return t.substring(0, max) + "…";
    }

    private static boolean isEmptyArray(JsonNode node) {
        return node == null || node.isMissingNode() || node.isNull() || !node.isArray() || node.isEmpty();
    }

    private static String safeName(String fileName) {
        return StringUtils.hasText(fileName) ? fileName.trim() : "附件";
    }
}
