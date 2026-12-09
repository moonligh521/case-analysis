package com.moonligh.caseanalysis.service.caseanalysis.slo;

import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import org.springframework.stereotype.Component;

/**
 * 按分析 runId（通常为 sessionId）持有全局 {@link AnalysisRunBudget}。
 * <p>仅在 P02 成功后 {@link #startIfAbsent}；P01 不得启动。进程内丢失时可按会话持久化的 startedAt 恢复。
 */
@Component
public class AnalysisRunBudgetFactory {

    private final ConcurrentHashMap<String, AnalysisRunBudget> byRun = new ConcurrentHashMap<>();

    public AnalysisRunBudget start(String runId) {
        return byRun.computeIfAbsent(runId, AnalysisRunBudget::start);
    }

    public AnalysisRunBudget startIfAbsent(String runId) {
        return start(runId);
    }

    /** 用已持久化的 startedAt 恢复，不重置墙钟；已存在则原样返回。 */
    public AnalysisRunBudget restoreIfAbsent(String runId, long startedAtMs) {
        return byRun.computeIfAbsent(runId, id -> new AnalysisRunBudget(id, startedAtMs));
    }

    public Optional<AnalysisRunBudget> find(String runId) {
        return Optional.ofNullable(byRun.get(runId));
    }
}
