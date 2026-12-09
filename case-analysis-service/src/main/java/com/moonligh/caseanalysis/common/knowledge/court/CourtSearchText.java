package com.moonligh.caseanalysis.common.knowledge.court;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import org.springframework.util.StringUtils;

/** 由官方名生成检索别称与 search_text。 */
public final class CourtSearchText {

    private CourtSearchText() {}

    public static List<String> generatedAliases(String officialName) {
        String name = officialName == null ? "" : officialName.trim();
        if (!StringUtils.hasText(name)) {
            return List.of();
        }
        LinkedHashSet<String> aliases = new LinkedHashSet<>();
        addIfDifferent(aliases, name, name.replace("人民法院", ""));
        addIfDifferent(aliases, name, name.replace("中级人民法院", "中院"));
        addIfDifferent(aliases, name, name.replace("高级人民法院", "高院"));
        addIfDifferent(aliases, name, name.replace("最高人民法院", "最高法"));
        return List.copyOf(aliases);
    }

    public static String searchText(String officialName, List<String> aliases) {
        LinkedHashSet<String> parts = new LinkedHashSet<>();
        if (StringUtils.hasText(officialName)) {
            parts.add(officialName.trim());
        }
        if (aliases != null) {
            for (String alias : aliases) {
                if (StringUtils.hasText(alias)) {
                    parts.add(alias.trim());
                }
            }
        }
        return String.join(" ", parts);
    }

    private static void addIfDifferent(LinkedHashSet<String> aliases, String official, String alias) {
        if (StringUtils.hasText(alias) && !alias.equals(official)) {
            aliases.add(alias);
        }
    }
}
