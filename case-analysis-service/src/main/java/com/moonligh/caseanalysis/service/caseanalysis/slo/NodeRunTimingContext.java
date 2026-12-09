package com.moonligh.caseanalysis.service.caseanalysis.slo;

import com.moonligh.caseanalysis.infra.caseanalysis.CaseAnalysisSessionDocument;

/**
 * 将当前线程 LLM 调用绑定到会话 nodeRun，供 {@code CaseAnalysisLlmRunner} 写入时序字段。
 */
public final class NodeRunTimingContext {

    private static final ThreadLocal<Binding> TL = new ThreadLocal<>();

    private NodeRunTimingContext() {}

    public record Binding(CaseAnalysisSessionDocument doc, String runId) {}

    public static void bind(CaseAnalysisSessionDocument doc, String runId) {
        if (doc == null || runId == null || runId.isBlank()) {
            TL.remove();
            return;
        }
        TL.set(new Binding(doc, runId));
    }

    public static Binding current() {
        return TL.get();
    }

    public static void clear() {
        TL.remove();
    }

    public static void runBound(CaseAnalysisSessionDocument doc, String runId, Runnable action) {
        Binding prev = TL.get();
        try {
            bind(doc, runId);
            action.run();
        } finally {
            if (prev == null) {
                clear();
            } else {
                TL.set(prev);
            }
        }
    }
}
