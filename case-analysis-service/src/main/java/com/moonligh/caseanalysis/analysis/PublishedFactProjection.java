package com.moonligh.caseanalysis.analysis;

import java.util.List;

/** 已发布成果中的事实投影。不含 P11 内部对象。 */
public record PublishedFactProjection(
        String factId, String kind, String value, String role, String state, List<String> sourceRefs) {

    public PublishedFactProjection {
        factId = factId == null ? "" : factId;
        kind = kind == null ? "" : kind;
        value = value == null ? "" : value;
        role = role == null ? "" : role;
        state = state == null ? "" : state;
        sourceRefs = sourceRefs == null ? List.of() : List.copyOf(sourceRefs);
    }
}
