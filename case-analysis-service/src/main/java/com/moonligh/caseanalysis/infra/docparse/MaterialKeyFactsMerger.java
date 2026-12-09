package com.moonligh.caseanalysis.infra.docparse;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.util.Iterator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.springframework.util.StringUtils;

/** 对确认稿分块提取的证据要素做确定性合并；绝不让合并阶段裁决事实冲突。 */
final class MaterialKeyFactsMerger {

    private static final String SCHEMA = "MATERIAL_KEY_FACTS_V1";

    private MaterialKeyFactsMerger() {}

    static JsonNode parse(ObjectMapper mapper, String raw) {
        if (!StringUtils.hasText(raw)) {
            return null;
        }
        String text = raw.trim();
        JsonNode direct = tryReadObject(mapper, text);
        if (direct != null) {
            return direct;
        }
        // 模型常包 markdown 围栏或前后说明文字
        String fenced = unwrapMarkdownFence(text);
        if (fenced != null) {
            JsonNode fromFence = tryReadObject(mapper, fenced);
            if (fromFence != null) {
                return fromFence;
            }
        }
        int start = text.indexOf('{');
        int end = text.lastIndexOf('}');
        if (start >= 0 && end > start) {
            return tryReadObject(mapper, text.substring(start, end + 1));
        }
        return null;
    }

    private static JsonNode tryReadObject(ObjectMapper mapper, String json) {
        try {
            JsonNode node = mapper.readTree(json);
            return node != null && node.isObject() ? node : null;
        } catch (Exception ignored) {
            return null;
        }
    }

    private static String unwrapMarkdownFence(String text) {
        String t = text.trim();
        if (!t.startsWith("```")) {
            int idx = t.indexOf("```");
            if (idx < 0) {
                return null;
            }
            t = t.substring(idx);
        }
        int firstNl = t.indexOf('\n');
        if (firstNl < 0) {
            return null;
        }
        String body = t.substring(firstNl + 1);
        int close = body.lastIndexOf("```");
        if (close >= 0) {
            body = body.substring(0, close);
        }
        return body.trim();
    }

    static ObjectNode merge(ObjectMapper mapper, List<JsonNode> partials, boolean truncated) {
        ObjectNode merged = mapper.createObjectNode();
        merged.put("schemaVersion", SCHEMA);
        Set<String> seen = new LinkedHashSet<>();
        for (JsonNode partial : partials) {
            if (partial == null || !partial.isObject()) {
                continue;
            }
            Iterator<Map.Entry<String, JsonNode>> it = partial.fields();
            while (it.hasNext()) {
                Map.Entry<String, JsonNode> field = it.next();
                String key = field.getKey();
                if ("schemaVersion".equals(key)) {
                    continue;
                }
                JsonNode value = field.getValue();
                if (value == null || value.isNull()) {
                    continue;
                }
                // LLM 偶尔将单个主体/事件输出为对象而非 Schema 要求的数组；
                // 合并前规范化，避免 withArray 在“对象→数组”跨分块时抛异常。
                value = normalizeCollection(mapper, key, value);
                if (value.isArray()) {
                    ArrayNode target = ensureArray(mapper, merged, key);
                    for (JsonNode item : value) {
                        String fingerprint = key + ':' + item.toString();
                        if (seen.add(fingerprint)) {
                            target.add(item);
                        }
                    }
                } else if (value.isObject() && merged.path(key).isObject()) {
                    // transaction 等嵌套对象来自不同候选窗时必须深合并；不能“先到先得”。
                    mergeObject(mapper, (ObjectNode) merged.get(key), (ObjectNode) value, seen, key);
                } else if (!merged.has(key)) {
                    merged.set(key, value);
                } else if (!merged.get(key).equals(value)) {
                    ArrayNode conflicts = ensureArray(mapper, merged, "uncertainties");
                    ObjectNode conflict = mapper.createObjectNode();
                    conflict.put("field", key);
                    conflict.put("reason", "分块内容存在不同表述，未自动择一");
                    conflict.set("values", mapper.createArrayNode().add(merged.get(key)).add(value));
                    conflicts.add(conflict);
                }
            }
        }
        ObjectNode coverage = merged.with("coverage");
        coverage.put("truncated", truncated);
        return merged;
    }

    private static JsonNode normalizeCollection(ObjectMapper mapper, String key, JsonNode value) {
        if (!value.isObject()) return value;
        return switch (key) {
            case "parties", "events", "disputeFacts", "evidencePurposes", "material_key_facts" ->
                    mapper.createArrayNode().add(value);
            default -> value;
        };
    }

    private static void mergeObject(ObjectMapper mapper, ObjectNode target, ObjectNode source,
            Set<String> seen, String path) {
        source.fields().forEachRemaining(entry -> {
            String key = entry.getKey();
            JsonNode value = normalizeNestedCollection(mapper, path, key, entry.getValue());
            JsonNode current = target.get(key);
            String child = path + "." + key;
            if (value == null || value.isNull()) return;
            if (value.isArray()) {
                ArrayNode array = ensureArray(mapper, target, key);
                for (JsonNode item : value) {
                    String fingerprint = child + ':' + item.toString();
                    if (seen.add(fingerprint)) array.add(item);
                }
            } else if (value.isObject() && current != null && current.isObject()) {
                mergeObject(mapper, (ObjectNode) current, (ObjectNode) value, seen, child);
            } else if (current == null || current.isNull() || current.isEmpty()) {
                target.set(key, value);
            } else if (!current.equals(value)) {
                ObjectNode conflict = ensureArray(mapper, target, "_mergeConflicts").addObject();
                conflict.put("field", child);
                conflict.set("values", mapper.createArrayNode().add(current).add(value));
            }
        });
    }

    private static JsonNode normalizeNestedCollection(ObjectMapper mapper, String path, String key, JsonNode value) {
        if (value == null || !value.isObject()) return value;
        // transaction 内的分期/金额同样必须是集合；LLM 输出单项对象时归一化。
        if (("transaction".equals(path) && ("paymentTerms".equals(key) || "contractAmounts".equals(key)))
                || "events".equals(key)) {
            return mapper.createArrayNode().add(value);
        }
        return value;
    }

    /** 将历史/模型写入的单对象集合安全升级为数组，禁止 Jackson 的 withArray 类型异常外溢。 */
    private static ArrayNode ensureArray(ObjectMapper mapper, ObjectNode parent, String key) {
        JsonNode current = parent.get(key);
        if (current == null || current.isNull()) return parent.putArray(key);
        if (current.isArray()) return (ArrayNode) current;
        ArrayNode array = mapper.createArrayNode().add(current);
        parent.set(key, array);
        return array;
    }

    /**
     * 律师/P03 紧凑文：硬事实段；不渲染【存疑】（uncertainties 仅保留在 JSON）。
     */
    static String renderCompact(JsonNode facts, String fileName) {
        StringBuilder out = new StringBuilder("【证据：")
                .append(StringUtils.hasText(fileName) ? fileName.trim() : "附件")
                .append("｜关键信息】");
        append(out, "材料", facts.path("material"));
        append(out, "主体", facts.path("parties"));
        appendTransaction(out, facts.path("transaction"));
        append(out, "履约事件", facts.path("events"));
        append(out, "争议相关", facts.path("disputeFacts"));
        append(out, "证明目的", facts.path("evidencePurposes"));
        return out.toString();
    }

    /**
     * 合同类关键槽位缺口（用于 PARTIAL message，不写入正文）。
     * 缺：主体 / 金额或付款 / 履约或验收类事件。
     */
    static List<String> contractSlotGaps(JsonNode facts) {
        List<String> gaps = new java.util.ArrayList<>();
        if (facts == null || !facts.isObject()) {
            gaps.add("主体");
            gaps.add("价款或付款");
            gaps.add("履约或验收");
            return gaps;
        }
        if (isEmptyArray(facts.path("parties"))) {
            gaps.add("主体");
        }
        JsonNode tx = facts.path("transaction");
        boolean hasMoney = false;
        if (tx != null && tx.isObject()) {
            hasMoney = !isEmptyArray(tx.path("contractAmounts"))
                    || !isEmptyArray(tx.path("paymentTerms"))
                    || textLooksLikeMoney(tx.toString());
        }
        if (!hasMoney) {
            JsonNode events = facts.path("events");
            if (events != null && events.isArray()) {
                for (JsonNode e : events) {
                    if (e != null && (StringUtils.hasText(e.path("amount").asText(null))
                            || "PAYMENT".equalsIgnoreCase(e.path("eventType").asText(""))
                            || textLooksLikeMoney(e.toString()))) {
                        hasMoney = true;
                        break;
                    }
                }
            }
        }
        if (!hasMoney) {
            gaps.add("价款或付款");
        }
        boolean hasPerformance = false;
        JsonNode events = facts.path("events");
        if (events != null && events.isArray()) {
            for (JsonNode e : events) {
                if (e == null) {
                    continue;
                }
                String type = e.path("eventType").asText("");
                if ("DELIVERY".equalsIgnoreCase(type)
                        || "ACCEPTANCE".equalsIgnoreCase(type)
                        || "SIGN".equalsIgnoreCase(type)
                        || "ORDER".equalsIgnoreCase(type)
                        || "PAYMENT".equalsIgnoreCase(type)
                        || "NOTICE".equalsIgnoreCase(type)
                        || StringUtils.hasText(e.path("description").asText(null))) {
                    hasPerformance = true;
                    break;
                }
            }
        }
        if (!hasPerformance && isEmptyArray(facts.path("disputeFacts"))) {
            gaps.add("履约或验收");
        }
        return gaps;
    }

    /**
     * 是否缺少价款/付款槽（有主体也不能跳过金额回填）。
     */
    static boolean missingMoneySlot(JsonNode facts) {
        return contractSlotGaps(facts).contains("价款或付款");
    }

    private static boolean isEmptyArray(JsonNode node) {
        return node == null || node.isMissingNode() || node.isNull() || !node.isArray() || node.isEmpty();
    }

    private static boolean textLooksLikeMoney(String text) {
        if (!StringUtils.hasText(text)) {
            return false;
        }
        return text.contains("元") || text.contains("价款") || text.contains("付款")
                || text.contains("金额") || text.matches("(?s).*\\d[\\d,]{2,}.*");
    }

    private static void append(StringBuilder out, String label, JsonNode node) {
        if (node == null || node.isMissingNode() || node.isNull() || node.isEmpty()) {
            return;
        }
        String text = node.toString();
        if (text.length() > 1600) {
            text = text.substring(0, 1600) + "…";
        }
        out.append('\n').append("【").append(label).append("】").append(text);
    }

    /**
     * 交易条款不能整体 JSON 截断：付款计划是下游的原子事实，必须逐期完整保留其存在性。
     * 单期过长只压缩引文，绝不因为前两期较长而删除后续期次。
     */
    private static void appendTransaction(StringBuilder out, JsonNode transaction) {
        if (transaction == null || !transaction.isObject()) return;
        out.append('\n').append("【交易/合同】");
        JsonNode amounts = transaction.path("contractAmounts");
        if (amounts.isArray() && !amounts.isEmpty()) {
            out.append("\n合同金额：");
            for (JsonNode amount : amounts) {
                String value = amount.path("value").asText(amount.path("amount").asText(""));
                if (StringUtils.hasText(value)) out.append(value).append('；');
            }
        }
        JsonNode terms = transaction.path("paymentTerms");
        if (terms.isArray()) {
            for (JsonNode term : terms) {
                String phase = term.path("phase").asText("");
                String value = term.path("conditions").asText(term.path("text").asText(term.path("quote").asText("")));
                if (!StringUtils.hasText(phase) && !StringUtils.hasText(value)) continue;
                out.append("\n付款期次").append(StringUtils.hasText(phase) ? " " + phase : "").append("：")
                        .append(clip(value, 420));
            }
        }
        JsonNode delivery = transaction.path("deliveryTerms");
        if (delivery.isArray() && !delivery.isEmpty()) append(out, "交付", delivery);
        JsonNode warranty = transaction.path("warrantyTerms");
        if (warranty.isArray() && !warranty.isEmpty()) append(out, "质保", warranty);
    }

    private static String clip(String text, int max) {
        if (!StringUtils.hasText(text)) return "";
        return text.length() <= max ? text : text.substring(0, max) + "…";
    }
}
