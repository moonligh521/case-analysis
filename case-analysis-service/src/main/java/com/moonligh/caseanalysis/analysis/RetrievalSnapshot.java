package com.moonligh.caseanalysis.analysis;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/** 一次检索快照。法条按法规名+条号去重，避免并行 Tab 重复占槽。 */
public record RetrievalSnapshot(
        String sessionId,
        String inputRevision,
        List<String> statuteKeys,
        List<String> caseKeys) {

    public RetrievalSnapshot {
        statuteKeys = statuteKeys == null ? List.of() : List.copyOf(statuteKeys);
        caseKeys = caseKeys == null ? List.of() : List.copyOf(caseKeys);
    }

    public static RetrievalSnapshot of(
            String sessionId, String inputRevision, List<String> statuteKeys, List<String> caseKeys) {
        Map<String, String> statutes = new LinkedHashMap<>();
        if (statuteKeys != null) {
            for (String key : statuteKeys) {
                if (key == null || key.isBlank()) {
                    continue;
                }
                statutes.putIfAbsent(dedupeKey(key), key);
            }
        }
        return new RetrievalSnapshot(
                sessionId, inputRevision, new ArrayList<>(statutes.values()), caseKeys);
    }

    static String dedupeKey(String raw) {
        int plus = raw.indexOf('+');
        String name = plus < 0 ? raw.trim() : raw.substring(0, plus).trim();
        String article = plus < 0 ? "" : raw.substring(plus + 1).replace("第", "").replace("条", "").trim();
        return name.toLowerCase(Locale.ROOT) + "+" + article;
    }
}
