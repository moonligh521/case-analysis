package com.moonligh.caseanalysis.service.caseanalysis.context;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import org.springframework.stereotype.Component;

/**
 * 节点专属事实排序：同时考虑当前任务、证据强度、冲突状态与信息增量。
 * 不过滤事实，只决定受预算约束上下文的优先次序，因此不会把待核/不利事实静默丢弃。
 */
@Component
public class FactRelevanceRanker {
    public List<String> rank(String nodeCode, List<String> facts, int limit) {
        if (facts == null) return List.of();
        List<Scored> rows = new ArrayList<>();
        for (int i = 0; i < facts.size(); i++) rows.add(new Scored(facts.get(i), score(nodeCode, facts.get(i), i), i));
        rows.sort(Comparator.comparingInt(Scored::score).reversed().thenComparingInt(Scored::index));
        return rows.stream().limit(limit).map(Scored::text).toList();
    }
    private int score(String node, String fact, int index) {
        String t = fact == null ? "" : fact.trim();
        String normalized = t.toLowerCase(Locale.ROOT);
        int score = Math.max(0, 20 - index); // 仅在同分时轻微保留原始顺序

        // 证据强度：已确认材料 > 明确文件定位 > 用户陈述/待核；冲突仍保留，但不伪装为事实。
        if (containsAny(t, "[材料", "[文件", "采购合同.pdf", "验收单", "发票", "银行流水", "鉴定")) score += 45;
        if (containsAny(t, "p.", "页", "条", "第3.")) score += 18;
        if (containsAny(t, "用户录入", "用户陈述", "主张")) score += 8;
        if (containsAny(t, "冲突", "待核", "不明", "未提供")) score += 22;

        // 信息增量：金额/日期/比例/主体/条款等可验证原子信息比泛化结论更值得进入有限上下文。
        if (normalized.matches(".*\\d{1,4}[年/-]\\d{1,2}.*") || containsAny(t, "元", "%", "％", "一期", "二期", "三期", "四期")) score += 16;
        if (containsAny(t, "甲方", "乙方", "原告", "被告", "合同", "验收", "交付", "付款", "赔偿")) score += 10;
        if (t.length() >= 24 && t.length() <= 360) score += 8;

        // 当前节点任务：合同和侵权都采用明确的争点词包，避免 P06/P07 只偏向付款类案件。
        for (String keyword : keywords(node)) if (normalized.contains(keyword)) score += 12;
        if ("P04".equals(node) && containsAny(t, "付款", "验收", "欠款", "违约", "抗辩", "因果", "过错", "损害")) score += 18;
        if ("P09".equals(node) && containsAny(t, "证据", "原件", "发票", "流水", "鉴定", "病历", "照片")) score += 18;
        return score;
    }

    private static List<String> keywords(String node) {
        return Map.of(
                "P04", List.of("付款", "验收", "违约", "抗辩", "侵权", "损害", "因果", "过错"),
                "P05", List.of("争议", "付款", "履行", "违约", "因果", "责任", "赔偿"),
                "P06", List.of("履行", "违约", "付款", "因果", "过错", "损害", "责任"),
                "P07", List.of("合同", "付款", "违约", "侵权", "因果", "过错", "赔偿"),
                "P08", List.of("主张", "抗辩", "待核", "合同", "侵权", "损害"),
                "P09", List.of("证据", "验收", "发票", "流水", "鉴定", "病历", "监控"),
                "P10", List.of("风险", "抗辩", "补强", "时效", "赔偿", "违约")
        ).getOrDefault(node == null ? "" : node.toUpperCase(Locale.ROOT), List.of());
    }

    private static boolean containsAny(String text, String... values) {
        return Arrays.stream(values).anyMatch(text::contains);
    }
    private record Scored(String text, int score, int index) {}
}
