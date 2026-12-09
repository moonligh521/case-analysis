package com.moonligh.caseanalysis.common.knowledge.court;

import java.util.List;

/**
 * 法院目录条目。运行时只加载 enabled=true。
 */
public record CourtEntry(
        long id,
        String officialName,
        String levelCode,
        String provinceName,
        List<String> aliases,
        String searchText,
        boolean enabled) {

    public CourtEntry {
        aliases = aliases == null ? List.of() : List.copyOf(aliases);
        searchText = searchText == null ? "" : searchText;
        officialName = officialName == null ? "" : officialName;
        levelCode = levelCode == null ? "" : levelCode;
        provinceName = provinceName == null ? "" : provinceName;
    }
}
