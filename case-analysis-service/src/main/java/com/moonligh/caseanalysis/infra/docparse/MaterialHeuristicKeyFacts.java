package com.moonligh.caseanalysis.infra.docparse;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.util.List;
import java.util.LinkedHashSet;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.springframework.util.StringUtils;

/**
 * LLM 抽槽不足时的确定性兜底：从确认稿抽取可核验的金额/付款/日期/主体片段。
 * 不编造、不补全 OCR 残缺字。
 */
final class MaterialHeuristicKeyFacts {

    /** ¥/￥ 金额可无「元」；千分位或普通数字+元。 */
    private static final Pattern MONEY = Pattern.compile(
            "[¥￥]\\s*([0-9]{1,3}(?:,[0-9]{3})+(?:\\.[0-9]+)?|[0-9]+(?:\\.[0-9]+)?)\\s*元?"
                    + "|([0-9]{1,3}(?:,[0-9]{3})+(?:\\.[0-9]+)?|[0-9]{4,}(?:\\.[0-9]+)?)\\s*元");

    /** 欠款/合计等标签邻近的数字（催款表常无「元」）。 */
    private static final Pattern MONEY_NEAR_LABEL = Pattern.compile(
            "(?:欠款|合计|应收|应付|催款|合同款|价款|金额|总价)[^\\d\\n]{0,24}"
                    + "([0-9]{1,3}(?:,[0-9]{3})+(?:\\.[0-9]{1,2})?|[0-9]+\\.[0-9]{1,2}|[0-9]{5,7})");

    private static final Pattern PAYMENT_TERM = Pattern.compile(
            "[^。；\\n]{0,12}(?:分[两二三四五六七八九十\\d]+期|分期|付款条件|支付方式|付款)[^。；\\n]{0,180}");
    private static final Pattern PAYMENT_CLAUSE = Pattern.compile(
            // OCR 常把“3.2、乙方”识别为“3.2乙方”；条款号后允许顿号、句点或直接接中文。
            "(?m)(?:^|\\n)\\s*(?:[-*•]\s*)?(\\d+\\.\\d+)(?:\\s*[、.．]|(?=[\\u4e00-\\u9fa5]))");
    private static final Pattern NEXT_SECTION = Pattern.compile("(?m)(?:^|\\n)\\s*第[一二三四五六七八九十\\d]+条");
    private static final Pattern PAGE_MARKER = Pattern.compile("【附件：[^｜】]+｜第\\s*(\\d+)\\s*/\\s*\\d+\\s*页】");

    private static final Pattern DATE = Pattern.compile("(20\\d{2}\\s*年\\s*\\d{1,2}\\s*月\\s*\\d{1,2}\\s*日)");
    private static final Pattern PARTY = Pattern.compile(
            "(甲\\s*方|乙\\s*方|验收单位|供货单位)\\s*(?:[：:]|为)?\\s*([\\u4e00-\\u9fa5A-Za-z0-9（）()]{2,30}?(?:公司|厂|中心|部|院|所|店))");

    private MaterialHeuristicKeyFacts() {}

    static ObjectNode build(ObjectMapper mapper, String fileName, String confirmedText) {
        ObjectNode root = mapper.createObjectNode();
        root.put("schemaVersion", "MATERIAL_KEY_FACTS_V1");
        ObjectNode material = root.putObject("material");
        material.put("type", "CONTRACT");
        material.put("title", StringUtils.hasText(fileName) ? fileName : "附件");
        ArrayNode parties = root.putArray("parties");
        ArrayNode amounts = mapper.createArrayNode();
        ArrayNode paymentTerms = mapper.createArrayNode();
        ArrayNode events = root.putArray("events");

        String text = confirmedText == null ? "" : confirmedText;
        Set<String> seenParty = new LinkedHashSet<>();
        Matcher pm = PARTY.matcher(text);
        // 这是原子事实兜底，不是展示摘要；不得因材料变大静默丢弃后续主体。
        while (pm.find()) {
            String role = pm.group(1).replaceAll("\\s+", "");
            String name = pm.group(2).trim();
            String key = role + ":" + name;
            if (!seenParty.add(key)) {
                continue;
            }
            ObjectNode p = parties.addObject();
            p.put("name", name);
            p.put("role", role);
            p.put("certainty", "UNCERTAIN");
            String quote = role + "：" + name;
            p.put("quote", quote.substring(0, Math.min(80, quote.length())));
        }

        collectAmounts(mapper, text, amounts);
        collectPaymentTerms(mapper, text, paymentTerms);

        ObjectNode tx = root.putObject("transaction");
        tx.set("contractAmounts", amounts);
        tx.set("paymentTerms", paymentTerms);
        tx.putArray("deliveryTerms");
        tx.putArray("warrantyTerms");
        tx.putArray("subjectMatter");

        Set<String> seenDate = new LinkedHashSet<>();
        Matcher dm = DATE.matcher(text);
        while (dm.find()) {
            String d = dm.group(1).replaceAll("\\s+", "");
            if (!seenDate.add(d)) {
                continue;
            }
            ObjectNode e = events.addObject();
            e.put("eventType", "OTHER");
            e.put("date", d);
            e.put("description", "原文日期");
            e.put("certainty", "UNCERTAIN");
            e.put("quote", d);
        }

        ObjectNode u = root.putArray("uncertainties").addObject();
        u.put("field", "extraction");
        u.put("reason", "金额/付款槽位由本地启发式从确认稿回填；请核对原文");
        ObjectNode coverage = root.putObject("coverage");
        coverage.put("truncated", true);
        return root;
    }

    /**
     * 保留模型已抽主体等字段，并入确认稿中可定位的金额与付款期次。
     * <p>调用方可在模型已返回部分付款期次时使用本方法：paymentTerms 的“非空”不等于付款计划完整。
     */
    static ObjectNode fillMissingMoneySlots(
            ObjectMapper mapper, JsonNode existing, String fileName, String confirmedText) {
        ObjectNode heuristic = build(mapper, fileName, confirmedText);
        if (existing == null || !existing.isObject()) {
            return heuristic;
        }
        ObjectNode out = existing.deepCopy();
        ObjectNode tx = ensureObject(out, "transaction");
        ArrayNode heuristicAmounts = (ArrayNode) heuristic.path("transaction").path("contractAmounts");
        ArrayNode heuristicPayments = (ArrayNode) heuristic.path("transaction").path("paymentTerms");
        boolean changed = false;
        if (isEmptyArray(tx.path("contractAmounts")) && heuristicAmounts != null && !heuristicAmounts.isEmpty()) {
            tx.set("contractAmounts", heuristicAmounts.deepCopy());
            changed = true;
        }
        if (heuristicPayments != null && !heuristicPayments.isEmpty()) {
            changed |= mergePaymentTerms(ensureArray(mapper, tx, "paymentTerms"), heuristicPayments);
        }
        if (isEmptyArray(out.path("parties")) && !isEmptyArray(heuristic.path("parties"))) {
            out.set("parties", heuristic.path("parties").deepCopy());
            changed = true;
        }
        if (changed) {
            ArrayNode uncertainties = ensureArray(mapper, out, "uncertainties");
            ObjectNode note = uncertainties.addObject();
            note.put("field", "transaction.paymentTerms");
            note.put("reason", "已将确认稿中可定位的金额/付款期次并入模型要素卡；请核对原文");
        }
        return out;
    }

    private static void collectAmounts(ObjectMapper mapper, String text, ArrayNode amounts) {
        Set<String> seen = new LinkedHashSet<>();
        Matcher mm = MONEY.matcher(text);
        while (mm.find()) {
            String raw = mm.group().replaceAll("\\s+", "");
            if (!seen.add(normalizeAmountKey(raw))) {
                continue;
            }
            ObjectNode a = amounts.addObject();
            a.put("value", raw);
            a.put("certainty", "UNCERTAIN");
            a.put("quote", raw.length() > 80 ? raw.substring(0, 80) : raw);
        }
        Matcher lm = MONEY_NEAR_LABEL.matcher(text);
        while (lm.find()) {
            String num = lm.group(1);
            String raw = num + "元";
            if (!seen.add(normalizeAmountKey(num))) {
                continue;
            }
            ObjectNode a = amounts.addObject();
            a.put("value", raw);
            a.put("certainty", "UNCERTAIN");
            String quote = lm.group().replaceAll("\\s+", " ").trim();
            a.put("quote", quote.length() > 80 ? quote.substring(0, 80) : quote);
        }
    }

    private static void collectPaymentTerms(ObjectMapper mapper, String text, ArrayNode paymentTerms) {
        Set<String> seen = new LinkedHashSet<>();
        List<ClauseWindow> clauses = paymentClauses(text);
        for (ClauseWindow clause : clauses) {
            String term = clause.text().replaceAll("\\s+", " ").trim();
            if (!seen.add(clause.phase() + ":" + term) || term.length() < 8) {
                continue;
            }
            ObjectNode p = paymentTerms.addObject();
            p.put("phase", clause.phase());
            p.put("conditions", term);
            p.put("text", term);
            p.put("certainty", "UNCERTAIN");
            p.put("quote", clip(term, 600));
            if (clause.pageNo() != null) {
                p.putArray("sourcePages").add(clause.pageNo());
            }
        }
        Matcher m = PAYMENT_TERM.matcher(text);
        while (m.find()) {
            String term = m.group().replaceAll("\\s+", " ").trim();
            if (term.length() < 4 || !seen.add(term)) {
                continue;
            }
            ObjectNode p = paymentTerms.addObject();
            p.put("text", term);
            p.put("certainty", "UNCERTAIN");
            p.put("quote", clip(term, 240));
        }
    }

    /** 同一付款章节内的 3.1–3.4 必须连续保留，不能只截命中词附近的一句。 */
    private static List<ClauseWindow> paymentClauses(String text) {
        List<ClauseWindow> out = new java.util.ArrayList<>();
        Matcher matcher = PAYMENT_CLAUSE.matcher(text);
        List<ClauseHit> hits = new java.util.ArrayList<>();
        while (matcher.find()) {
            hits.add(new ClauseHit(matcher.start(), matcher.group(1)));
        }
        for (int i = 0; i < hits.size(); i++) {
            int start = hits.get(i).offset();
            int end = i + 1 < hits.size() ? hits.get(i + 1).offset() : nextSectionOffset(text, start);
            String value = text.substring(start, Math.max(start, end));
            if (!containsPaymentKeyword(value)) {
                continue;
            }
            out.add(new ClauseWindow(hits.get(i).phase(), value, pageAt(text, start)));
        }
        return out;
    }

    private static int nextSectionOffset(String text, int from) {
        Matcher matcher = NEXT_SECTION.matcher(text);
        return matcher.find(from) ? matcher.start() : text.length();
    }

    private static Integer pageAt(String text, int offset) {
        Matcher matcher = PAGE_MARKER.matcher(text.substring(0, Math.min(offset + 1, text.length())));
        Integer page = null;
        while (matcher.find()) {
            page = Integer.valueOf(matcher.group(1));
        }
        return page;
    }

    private static boolean containsPaymentKeyword(String value) {
        return value.contains("付款") || value.contains("支付") || value.contains("价款")
                || value.contains("质保") || value.contains("发票") || value.contains("验收");
    }

    private static boolean mergePaymentTerms(ArrayNode target, ArrayNode candidates) {
        Set<String> existing = new LinkedHashSet<>();
        for (JsonNode node : target) {
            existing.add(node.path("phase").asText() + ":" + node.path("quote").asText());
        }
        boolean changed = false;
        for (JsonNode node : candidates) {
            String key = node.path("phase").asText() + ":" + node.path("quote").asText();
            if (existing.add(key)) {
                target.add(node.deepCopy());
                changed = true;
            }
        }
        return changed;
    }

    private static String clip(String text, int max) {
        return text.length() > max ? text.substring(0, max) : text;
    }

    private record ClauseHit(int offset, String phase) {}

    private record ClauseWindow(String phase, String text, Integer pageNo) {}

    private static String normalizeAmountKey(String raw) {
        return raw.replace("¥", "").replace("￥", "").replace("元", "").replace(",", "").trim();
    }

    private static boolean isEmptyArray(JsonNode node) {
        return node == null || node.isMissingNode() || node.isNull() || !node.isArray() || node.isEmpty();
    }

    private static ObjectNode ensureObject(ObjectNode parent, String key) {
        JsonNode current = parent.get(key);
        if (current != null && current.isObject()) return (ObjectNode) current;
        ObjectNode object = parent.objectNode();
        if (current != null && !current.isNull()) object.set("_legacyValue", current);
        parent.set(key, object);
        return object;
    }

    private static ArrayNode ensureArray(ObjectMapper mapper, ObjectNode parent, String key) {
        JsonNode current = parent.get(key);
        if (current == null || current.isNull()) return parent.putArray(key);
        if (current.isArray()) return (ArrayNode) current;
        ArrayNode array = mapper.createArrayNode().add(current);
        parent.set(key, array);
        return array;
    }
}
