package com.moonligh.caseanalysis.common.knowledge;

import java.util.List;

public record KnowledgeQuery(String text, List<String> issues, KnowledgeKind kind) {

    public KnowledgeQuery {
        text = text == null ? "" : text;
        issues = issues == null ? List.of() : List.copyOf(issues);
        kind = kind == null ? KnowledgeKind.BOTH : kind;
    }

    public static KnowledgeQuery statutes(String text, List<String> issues) {
        return new KnowledgeQuery(text, issues, KnowledgeKind.STATUTE);
    }

    public static KnowledgeQuery cases(String text, List<String> issues) {
        return new KnowledgeQuery(text, issues, KnowledgeKind.CASE);
    }
}
