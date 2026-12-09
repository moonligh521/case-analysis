package com.moonligh.caseanalysis.common.knowledge.court;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import org.springframework.util.StringUtils;

/**
 * 全模糊匹配：空白拆段，每一段都必须出现在官方名、别称或 search_text。
 */
public final class CourtFuzzyMatcher {

    private CourtFuzzyMatcher() {}

    public static boolean matches(CourtEntry court, String keyword) {
        if (court == null || !court.enabled()) {
            return false;
        }
        List<String> tokens = tokens(keyword);
        if (tokens.isEmpty()) {
            return false;
        }
        String haystack = haystack(court);
        for (String token : tokens) {
            if (!haystack.contains(token)) {
                return false;
            }
        }
        return true;
    }

    public static List<CourtEntry> search(List<CourtEntry> courts, String keyword, int limit) {
        int lim = Math.min(Math.max(limit, 1), 20);
        if (courts == null || courts.isEmpty() || tokens(keyword).isEmpty()) {
            return List.of();
        }
        List<CourtEntry> hits = new ArrayList<>();
        for (CourtEntry court : courts) {
            if (matches(court, keyword)) {
                hits.add(court);
            }
        }
        String kw = keyword == null ? "" : keyword.trim();
        hits.sort(Comparator
                .comparingInt((CourtEntry c) -> rank(c, kw))
                .thenComparing(CourtEntry::levelCode)
                .thenComparing(CourtEntry::officialName));
        if (hits.size() > lim) {
            return List.copyOf(hits.subList(0, lim));
        }
        return List.copyOf(hits);
    }

    public static Optional<CourtEntry> resolve(List<CourtEntry> courts, String raw) {
        List<CourtEntry> hits = search(courts, raw, 20);
        if (hits.size() == 1) {
            return Optional.of(hits.get(0));
        }
        return Optional.empty();
    }

    static int rank(CourtEntry court, String keyword) {
        String kw = keyword == null ? "" : keyword.trim();
        String name = court.officialName();
        if (name.equals(kw)) {
            return 0;
        }
        String lowerName = name.toLowerCase(Locale.ROOT);
        String lowerKw = kw.toLowerCase(Locale.ROOT);
        if (lowerName.contains(lowerKw) && StringUtils.hasText(kw)) {
            return 1;
        }
        for (String alias : court.aliases()) {
            if (alias != null && alias.contains(kw)) {
                return 2;
            }
        }
        return 3;
    }

    static List<String> tokens(String keyword) {
        if (!StringUtils.hasText(keyword)) {
            return List.of();
        }
        String[] parts = keyword.trim().split("\\s+");
        List<String> out = new ArrayList<>();
        for (String part : parts) {
            if (StringUtils.hasText(part)) {
                out.add(part);
            }
        }
        return out;
    }

    private static String haystack(CourtEntry court) {
        if (StringUtils.hasText(court.searchText())) {
            return court.searchText();
        }
        StringBuilder sb = new StringBuilder(court.officialName());
        for (String alias : court.aliases()) {
            sb.append(' ').append(alias);
        }
        return sb.toString();
    }
}
