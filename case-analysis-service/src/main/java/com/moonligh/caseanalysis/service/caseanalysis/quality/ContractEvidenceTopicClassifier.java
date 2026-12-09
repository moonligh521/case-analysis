package com.moonligh.caseanalysis.service.caseanalysis.quality;

import java.io.InputStream;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;
import org.yaml.snakeyaml.Yaml;

/**
 * 合同证据主题分类：词组组 + 可选上下文词，词典来自 classpath YAML。
 */
@Component
public class ContractEvidenceTopicClassifier {

    private final Map<ContractEvidenceTopic, TopicRule> rules;

    public ContractEvidenceTopicClassifier() {
        this.rules = loadRules();
    }

    public ContractEvidenceTopic classify(String text) {
        if (!StringUtils.hasText(text)) {
            return ContractEvidenceTopic.OTHER;
        }
        String n = text.toLowerCase(Locale.ROOT);
        // 质量主题优先于验收（整改/质保可与验收并存）
        if (matches(n, rules.get(ContractEvidenceTopic.QUALITY_AND_WARRANTY))) {
            return ContractEvidenceTopic.QUALITY_AND_WARRANTY;
        }
        if (matches(n, rules.get(ContractEvidenceTopic.PROCEDURAL_METADATA))) {
            return ContractEvidenceTopic.PROCEDURAL_METADATA;
        }
        if (matchesBreach(n, rules.get(ContractEvidenceTopic.BREACH_AND_NOTICE))) {
            return ContractEvidenceTopic.BREACH_AND_NOTICE;
        }
        // 欠款单独命中归付款条件
        if (containsAny(n, "欠款", "尚欠", "欠付")
                && !containsAny(n, "违约金", "逾期", "催告", "解除", "利息", "资金占用")) {
            return ContractEvidenceTopic.PAYMENT_CONDITION;
        }
        ContractEvidenceTopic[] ordered = {
            ContractEvidenceTopic.PAYMENT_AMOUNT_AND_FLOW,
            ContractEvidenceTopic.PAYMENT_CONDITION,
            ContractEvidenceTopic.ACCEPTANCE_AND_COMPLETION,
            ContractEvidenceTopic.CONTRACT_FORMATION,
            ContractEvidenceTopic.PRICE_AND_SETTLEMENT,
            ContractEvidenceTopic.PERFORMANCE_AND_DELIVERY,
            ContractEvidenceTopic.SUBJECT_AND_SCOPE
        };
        for (ContractEvidenceTopic topic : ordered) {
            if (matches(n, rules.get(topic))) {
                return topic;
            }
        }
        return ContractEvidenceTopic.OTHER;
    }

    private static boolean matchesBreach(String n, TopicRule rule) {
        if (rule == null || !containsAny(n, rule.includeAny)) {
            return false;
        }
        // 仅命中 excludeOnly 且未命中真正违约词 → 不归 BREACH
        if (containsAny(n, rule.excludeOnly) && !containsAny(n, rule.includeAny)) {
            return false;
        }
        boolean onlyDebt = containsAny(n, "欠款", "尚欠", "欠付")
                && !containsAny(n, "违约金", "逾期", "催告", "解除", "利息", "资金占用", "违约通知", "书面通知");
        return !onlyDebt;
    }

    private static boolean matches(String n, TopicRule rule) {
        if (rule == null || rule.includeAny == null || rule.includeAny.isEmpty()) {
            return false;
        }
        if (!containsAny(n, rule.includeAny)) {
            return false;
        }
        if (rule.requireAny != null && !rule.requireAny.isEmpty() && !containsAny(n, rule.requireAny)) {
            return false;
        }
        if (rule.excludeOnly != null && !rule.excludeOnly.isEmpty()) {
            // 若文本仅由 exclude 槽位构成且无其它 include 强化，则排除
            boolean hitExclude = containsAny(n, rule.excludeOnly);
            boolean hitStrongInclude = containsAny(n, rule.includeAny.stream()
                    .filter(x -> rule.excludeOnly.stream().noneMatch(x::contains))
                    .toList());
            if (hitExclude && !hitStrongInclude && rule.requireAny == null) {
                // PAYMENT_AMOUNT: 合同金额单独不命中
                if (containsAny(n, "合同金额", "合同总价")
                        && !containsAny(n, "银行流水", "付款凭证", "核销", "对账", "已付")) {
                    return false;
                }
            }
        }
        return true;
    }

    private static boolean containsAny(String text, List<String> markers) {
        if (markers == null || markers.isEmpty()) {
            return false;
        }
        for (String m : markers) {
            if (StringUtils.hasText(m) && text.contains(m.toLowerCase(Locale.ROOT))) {
                return true;
            }
        }
        return false;
    }

    private static boolean containsAny(String text, String... markers) {
        for (String m : markers) {
            if (text.contains(m.toLowerCase(Locale.ROOT))) {
                return true;
            }
        }
        return false;
    }

    @SuppressWarnings("unchecked")
    private static Map<ContractEvidenceTopic, TopicRule> loadRules() {
        Map<ContractEvidenceTopic, TopicRule> out = new EnumMap<>(ContractEvidenceTopic.class);
        try (InputStream in = ContractEvidenceTopicClassifier.class.getClassLoader()
                .getResourceAsStream("caseanalysis/contract-evidence-topic.yml")) {
            if (in == null) {
                return defaultRules(out);
            }
            Yaml yaml = new Yaml();
            Map<String, Object> root = yaml.load(in);
            if (root == null) {
                return defaultRules(out);
            }
            for (Map.Entry<String, Object> e : root.entrySet()) {
                ContractEvidenceTopic topic;
                try {
                    topic = ContractEvidenceTopic.valueOf(e.getKey());
                } catch (IllegalArgumentException ex) {
                    continue;
                }
                Map<String, Object> body = e.getValue() instanceof Map<?, ?> m
                        ? (Map<String, Object>) m
                        : Map.of();
                out.put(topic, new TopicRule(
                        toStringList(body.get("includeAny")),
                        toStringList(body.get("requireAny")),
                        toStringList(body.get("excludeOnly"))));
            }
            return out.isEmpty() ? defaultRules(out) : out;
        } catch (Exception e) {
            return defaultRules(out);
        }
    }

    private static Map<ContractEvidenceTopic, TopicRule> defaultRules(
            Map<ContractEvidenceTopic, TopicRule> out) {
        out.put(ContractEvidenceTopic.BREACH_AND_NOTICE, new TopicRule(
                List.of("违约金", "逾期", "催告", "解除", "违约通知", "书面通知", "资金占用损失", "利息"),
                List.of(),
                List.of("欠款", "尚欠", "欠付")));
        out.put(ContractEvidenceTopic.PROCEDURAL_METADATA, new TopicRule(
                List.of("承办法院", "法院填写", "承办法官", "法官填写", "案号", "审判长", "书记员"),
                List.of(),
                List.of()));
        out.put(ContractEvidenceTopic.PAYMENT_CONDITION, new TopicRule(
                List.of("付款", "支付", "结算", "进度款", "预付款", "尾款"),
                List.of("条件", "期限", "发票", "审批", "回款", "到期"),
                List.of()));
        out.put(ContractEvidenceTopic.PAYMENT_AMOUNT_AND_FLOW, new TopicRule(
                List.of("银行流水", "付款凭证", "已付", "核销", "对账", "流水"),
                List.of(),
                List.of("合同金额", "合同总价")));
        out.put(ContractEvidenceTopic.ACCEPTANCE_AND_COMPLETION, new TopicRule(
                List.of("验收", "竣工", "交付", "签收", "终验"),
                List.of(),
                List.of()));
        out.put(ContractEvidenceTopic.QUALITY_AND_WARRANTY, new TopicRule(
                List.of("质保", "保修", "整改", "缺陷", "返修", "质量异议"),
                List.of(),
                List.of()));
        return out;
    }

    private static List<String> toStringList(Object value) {
        if (!(value instanceof List<?> list)) {
            return List.of();
        }
        List<String> out = new ArrayList<>();
        for (Object o : list) {
            if (o != null) {
                out.add(String.valueOf(o));
            }
        }
        return out;
    }

    private record TopicRule(List<String> includeAny, List<String> requireAny, List<String> excludeOnly) {
        TopicRule {
            includeAny = includeAny == null ? List.of() : List.copyOf(includeAny);
            requireAny = requireAny == null ? List.of() : List.copyOf(requireAny);
            excludeOnly = excludeOnly == null ? List.of() : List.copyOf(excludeOnly);
        }
    }
}
