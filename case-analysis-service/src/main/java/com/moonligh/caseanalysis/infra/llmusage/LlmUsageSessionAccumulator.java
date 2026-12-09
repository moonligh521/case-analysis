package com.moonligh.caseanalysis.infra.llmusage;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

/**
 * 按 sessionId 累加案情分析段与文书起草段 token。
 * 在 recorder.record 入队时同步更新，避免汇总时明细尚未落库。
 */
@Component
public class LlmUsageSessionAccumulator {

    public record StageAgg(int calls, int totalTokens) {
    }

    public record Snapshot(
            int callCount,
            int promptTokens,
            int completionTokens,
            int totalTokens,
            Map<Integer, StageAgg> breakdown) {
    }

    private static final class Mutable {
        int callCount;
        int promptTokens;
        int completionTokens;
        int totalTokens;
        final Map<Integer, int[]> breakdown = new LinkedHashMap<>();
    }

    private final ConcurrentHashMap<String, Mutable> bySession = new ConcurrentHashMap<>();

    public void add(LlmUsageRecord record) {
        if (record == null
                || record.stage() == null
                || !(record.stage().isCaseAnalysis() || record.stage().isDocumentDraft())
                || !StringUtils.hasText(record.sessionId())) {
            return;
        }
        Mutable m = bySession.computeIfAbsent(record.sessionId(), k -> new Mutable());
        synchronized (m) {
            m.callCount++;
            m.promptTokens += record.promptTokens();
            m.completionTokens += record.completionTokens();
            m.totalTokens += record.totalTokens();
            int[] cell = m.breakdown.computeIfAbsent(record.stage().getCode(), k -> new int[2]);
            cell[0]++;
            cell[1] += record.totalTokens();
        }
    }

    public Snapshot snapshot(String sessionId) {
        if (!StringUtils.hasText(sessionId)) {
            return null;
        }
        Mutable m = bySession.get(sessionId);
        if (m == null) {
            return null;
        }
        synchronized (m) {
            Map<Integer, StageAgg> bd = new LinkedHashMap<>();
            for (Map.Entry<Integer, int[]> e : m.breakdown.entrySet()) {
                bd.put(e.getKey(), new StageAgg(e.getValue()[0], e.getValue()[1]));
            }
            return new Snapshot(m.callCount, m.promptTokens, m.completionTokens, m.totalTokens, bd);
        }
    }

    /**
     * 进程重启后账本为空：把库里已有的会话行拷回内存。该 session 已有 Mutable 则 no-op。
     */
    public void seedIfAbsent(String sessionId, Snapshot snap) {
        if (!StringUtils.hasText(sessionId) || snap == null) {
            return;
        }
        bySession.computeIfAbsent(sessionId.trim(), k -> copy(snap));
    }

    private static Mutable copy(Snapshot snap) {
        Mutable m = new Mutable();
        m.callCount = snap.callCount();
        m.promptTokens = snap.promptTokens();
        m.completionTokens = snap.completionTokens();
        m.totalTokens = snap.totalTokens();
        if (snap.breakdown() != null) {
            for (Map.Entry<Integer, StageAgg> e : snap.breakdown().entrySet()) {
                StageAgg agg = e.getValue();
                if (agg == null) {
                    continue;
                }
                m.breakdown.put(e.getKey(), new int[]{agg.calls(), agg.totalTokens()});
            }
        }
        return m;
    }
}
