package com.moonligh.caseanalysis.service.caseanalysis.extend;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

/**
 * P10 上下文收敛：仅争点/付款状态/已验证结论/待核项，禁止 OCR 原文与类案全文。
 */
@Component
public class ExtendTabContextPolicy {

    public static final int MAX_FACTS_PER_ISSUE = 5;
    public static final int MAX_LAW_CONCLUSIONS = 3;

    @SuppressWarnings("unchecked")
    public Map<String, Object> trim(Map<String, Object> compiledPayload) {
        if (compiledPayload == null || compiledPayload.isEmpty()) {
            return Map.of();
        }
        Map<String, Object> out = new LinkedHashMap<>();
        copyIfPresent(compiledPayload, out, "sessionId");
        copyIfPresent(compiledPayload, out, "causeCode");
        copyIfPresent(compiledPayload, out, "causeName");
        copyIfPresent(compiledPayload, out, "pendingChecks");
        copyIfPresent(compiledPayload, out, "requiredEvidence");
        Object disputes = compiledPayload.get("disputes");
        if (disputes instanceof List<?> list) {
            List<Map<String, Object>> trimmed = new ArrayList<>();
            for (Object row : list) {
                if (!(row instanceof Map<?, ?> m)) {
                    continue;
                }
                Map<String, Object> issue = new LinkedHashMap<>();
                putText(issue, "issueId", m.get("issueId") != null ? m.get("issueId") : m.get("id"));
                putText(issue, "issueTitle", m.get("issueTitle") != null ? m.get("issueTitle") : m.get("title"));
                Object facts = m.get("verifiedFacts");
                if (facts instanceof List<?> fList) {
                    issue.put("verifiedFacts", fList.stream().limit(MAX_FACTS_PER_ISSUE).toList());
                }
                trimmed.add(issue);
            }
            out.put("disputes", trimmed);
        }
        Object phases = compiledPayload.get("paymentPhases");
        if (phases instanceof List<?> list) {
            List<Map<String, Object>> trimmed = new ArrayList<>();
            for (Object row : list) {
                if (!(row instanceof Map<?, ?> m)) {
                    continue;
                }
                Map<String, Object> phase = new LinkedHashMap<>();
                putText(phase, "phase", m.get("phase"));
                putText(phase, "conditionStatus", m.get("conditionStatus"));
                putText(phase, "ratio", m.get("ratio"));
                putText(phase, "amount", m.get("amount"));
                trimmed.add(phase);
            }
            out.put("paymentPhases", trimmed);
        }
        Object laws = compiledPayload.get("verifiedLawConclusions");
        if (laws instanceof List<?> list) {
            out.put("verifiedLawConclusions", list.stream().limit(MAX_LAW_CONCLUSIONS).toList());
        } else {
            Object lawApply = compiledPayload.get("lawApply");
            if (lawApply instanceof Map<?, ?> la && la.get("statutes") instanceof List<?> statutes) {
                out.put("verifiedLawConclusions", statutes.stream().limit(MAX_LAW_CONCLUSIONS).toList());
            }
        }
        // 显式剔除重字段
        out.remove("ocrText");
        out.remove("caseHits");
        out.remove("similarCases");
        out.remove("attachmentBodies");
        return out;
    }

    private static void copyIfPresent(Map<String, Object> src, Map<String, Object> dst, String key) {
        if (src.containsKey(key) && src.get(key) != null) {
            dst.put(key, src.get(key));
        }
    }

    private static void putText(Map<String, Object> dst, String key, Object value) {
        if (value == null) {
            return;
        }
        String text = String.valueOf(value);
        if (StringUtils.hasText(text)) {
            dst.put(key, text);
        }
    }
}
