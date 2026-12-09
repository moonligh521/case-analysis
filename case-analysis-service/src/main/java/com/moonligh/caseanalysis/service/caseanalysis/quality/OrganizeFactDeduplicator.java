package com.moonligh.caseanalysis.service.caseanalysis.quality;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;
import org.springframework.util.StringUtils;

/**
 * 结构化梳理事实去重：按 factType + normalizedValue 合并，并集 sourceIds / pages，不丢来源。
 */
public final class OrganizeFactDeduplicator {

    private OrganizeFactDeduplicator() {}

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class OrganizeFact {
        private String factType;
        private String normalizedValue;
        private String text;
        @Builder.Default
        private List<String> sourceIds = new ArrayList<>();
        @Builder.Default
        private List<Integer> pages = new ArrayList<>();
    }

    public static List<OrganizeFact> merge(List<OrganizeFact> facts) {
        if (facts == null || facts.isEmpty()) {
            return List.of();
        }
        Map<String, OrganizeFact> byKey = new LinkedHashMap<>();
        for (OrganizeFact fact : facts) {
            if (fact == null) {
                continue;
            }
            String key = mergeKey(fact);
            OrganizeFact existing = byKey.get(key);
            if (existing == null) {
                byKey.put(key, copyOf(fact));
            } else {
                unionInto(existing, fact);
            }
        }
        return new ArrayList<>(byKey.values());
    }

    /**
     * 对 snapshot 字符串事实做兼容去重（委托 hardened {@link P03FactDeduplicator}），保留页码线索。
     */
    public static void mergeSnapshotFacts(com.moonligh.caseanalysis.domain.caseanalysis.model.CaseOrganizeSnapshot snap) {
        if (snap == null || snap.getFacts() == null || snap.getFacts().isEmpty()) {
            return;
        }
        snap.setFacts(P03FactDeduplicator.deduplicate(snap.getFacts()));
    }

    private static String mergeKey(OrganizeFact fact) {
        String type = fact.getFactType() == null ? "" : fact.getFactType().trim().toUpperCase(Locale.ROOT);
        String value = normalize(fact.getNormalizedValue());
        if (!StringUtils.hasText(value)) {
            value = normalize(fact.getText());
        }
        return type + "|" + value;
    }

    private static String normalize(String raw) {
        if (!StringUtils.hasText(raw)) {
            return "";
        }
        return raw.replaceAll("\\s+", "").toLowerCase(Locale.ROOT);
    }

    private static OrganizeFact copyOf(OrganizeFact fact) {
        OrganizeFact copy = new OrganizeFact();
        copy.setFactType(fact.getFactType());
        copy.setNormalizedValue(fact.getNormalizedValue());
        copy.setText(fact.getText());
        copy.setSourceIds(new ArrayList<>(fact.getSourceIds() == null ? List.of() : fact.getSourceIds()));
        copy.setPages(new ArrayList<>(fact.getPages() == null ? List.of() : fact.getPages()));
        return copy;
    }

    private static void unionInto(OrganizeFact target, OrganizeFact extra) {
        if (!StringUtils.hasText(target.getText()) && StringUtils.hasText(extra.getText())) {
            target.setText(extra.getText());
        } else if (StringUtils.hasText(extra.getText())
                && target.getText() != null
                && extra.getText().length() > target.getText().length()) {
            target.setText(extra.getText());
        }
        LinkedHashSet<String> sources = new LinkedHashSet<>(
                target.getSourceIds() == null ? List.of() : target.getSourceIds());
        if (extra.getSourceIds() != null) {
            sources.addAll(extra.getSourceIds());
        }
        target.setSourceIds(new ArrayList<>(sources));

        LinkedHashSet<Integer> pages = new LinkedHashSet<>(
                target.getPages() == null ? List.of() : target.getPages());
        if (extra.getPages() != null) {
            pages.addAll(extra.getPages());
        }
        target.setPages(new ArrayList<>(pages));
    }
}
