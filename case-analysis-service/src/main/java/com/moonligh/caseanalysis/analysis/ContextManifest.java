package com.moonligh.caseanalysis.analysis;

import java.util.List;
import java.util.Map;

/** 每次编译写入的上下文清单：revision、字段长度、裁剪动作、最终字符数。 */
public record ContextManifest(
        String inputRevision,
        Map<String, Integer> fieldLengths,
        List<String> trimActions,
        int finalChars,
        boolean sharded) {

    public static final int TAB_BUDGET_CHARS = 5_000;

    public ContextManifest {
        fieldLengths = fieldLengths == null ? Map.of() : Map.copyOf(fieldLengths);
        trimActions = trimActions == null ? List.of() : List.copyOf(trimActions);
    }
}
