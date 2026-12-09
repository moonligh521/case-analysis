package com.moonligh.caseanalysis.analysis;

import java.util.List;

/** 已确认或因上游 OCR 失效的事实。必须带 sourceIds。 */
public record ConfirmedFact(
        String factId,
        String text,
        String status,
        List<FactSourceAnchor> sources) {

    public static final String CONFIRMED = "CONFIRMED";
    public static final String STALE = "STALE";

    public ConfirmedFact {
        sources = sources == null ? List.of() : List.copyOf(sources);
    }

    public ConfirmedFact withStatus(String nextStatus) {
        return new ConfirmedFact(factId, text, nextStatus, sources);
    }
}
