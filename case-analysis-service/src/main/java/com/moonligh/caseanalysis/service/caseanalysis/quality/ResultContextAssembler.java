package com.moonligh.caseanalysis.service.caseanalysis.quality;

import com.moonligh.caseanalysis.analysis.ResultTabContextCatalog;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.springframework.stereotype.Component;

/**
 * 按 Tab 策略组装成果上下文。不可裁剪字段超预算时返回 {@link ResultContextStatus#NEEDS_SHARDING}，不得调用模型。
 */
@Component
public class ResultContextAssembler {

    public ResultTabContext assemble(ResultTab tab, ResultInputSnapshot input, int maxChars) {
        if (tab == null) {
            throw new IllegalArgumentException("result tab required");
        }
        int budget = Math.max(1, maxChars);
        ResultInputSnapshot in = input == null
                ? new ResultInputSnapshot("", Map.of(), List.of(), List.of(), List.of(), List.of(),
                        List.of(), List.of(), List.of(), List.of(), List.of(), List.of())
                : input;

        Map<String, String> fields = new LinkedHashMap<>(in.fields());
        List<String> trimmed = new ArrayList<>();

        for (String forbidden : ResultTabContextCatalog.forbiddenOf(tab.code())) {
            if (fields.remove(forbidden) != null) {
                trimmed.add(dropAction(forbidden));
            }
        }
        for (String croppable : ResultTabContextCatalog.croppableOf(tab.code())) {
            if (fields.remove(croppable) != null) {
                trimmed.add("CROP_" + toSnake(croppable));
            }
        }

        int uncroppableChars = 0;
        for (String key : ResultTabContextCatalog.uncroppableOf(tab.code())) {
            String value = fields.get(key);
            if (value != null && !value.isBlank()) {
                uncroppableChars += value.length();
            }
        }
        if (uncroppableChars > budget) {
            trimmed.add("NEEDS_SHARDING_UNCROPPABLE");
            return ResultTabContext.needsSharding(
                    join(fields),
                    uncroppableChars,
                    in.factIds(),
                    in.sourceIds(),
                    trimmed);
        }

        String payload = join(fields);
        if (payload.length() > budget) {
            trimSoftFields(fields, ResultTabContextCatalog.uncroppableOf(tab.code()), budget, trimmed);
            payload = join(fields);
            int remainingUncroppable = 0;
            for (String key : ResultTabContextCatalog.uncroppableOf(tab.code())) {
                String value = fields.get(key);
                if (value != null) {
                    remainingUncroppable += value.length();
                }
            }
            if (payload.length() > budget || remainingUncroppable > budget) {
                trimmed.add("NEEDS_SHARDING_AFTER_CROP");
                return ResultTabContext.needsSharding(
                        payload,
                        Math.max(payload.length(), remainingUncroppable),
                        in.factIds(),
                        in.sourceIds(),
                        trimmed);
            }
        }

        Set<String> includedFacts = new LinkedHashSet<>(in.factIds());
        Set<String> includedSources = new LinkedHashSet<>(in.sourceIds());
        return ResultTabContext.ready(
                payload, payload.length(), List.copyOf(includedFacts), List.copyOf(includedSources), trimmed);
    }

    private static void trimSoftFields(
            Map<String, String> fields, List<String> uncroppable, int budget, List<String> trimmed) {
        Set<String> keep = new LinkedHashSet<>(uncroppable);
        List<String> softKeys = fields.keySet().stream().filter(k -> !keep.contains(k)).toList();
        for (String key : softKeys) {
            if (join(fields).length() <= budget) {
                break;
            }
            if (fields.remove(key) != null) {
                trimmed.add("TRIM_" + toSnake(key));
            }
        }
    }

    private static String join(Map<String, String> fields) {
        StringBuilder out = new StringBuilder();
        fields.forEach((key, value) -> {
            if (value == null || value.isBlank()) {
                return;
            }
            if (!out.isEmpty()) {
                out.append('\n');
            }
            out.append(key).append('=').append(value);
        });
        return out.toString();
    }

    private static String dropAction(String field) {
        return "DROP_" + toSnake(field);
    }

    private static String toSnake(String field) {
        return field.replaceAll("([a-z])([A-Z])", "$1_$2").toUpperCase();
    }
}
