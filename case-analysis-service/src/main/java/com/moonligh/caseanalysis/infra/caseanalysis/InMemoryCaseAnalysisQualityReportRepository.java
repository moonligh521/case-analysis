package com.moonligh.caseanalysis.infra.caseanalysis;

import com.moonligh.caseanalysis.domain.caseanalysis.model.NodeQualityReport;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import org.springframework.context.annotation.Primary;
import org.springframework.stereotype.Repository;

/** 内存实现，供 OBSERVE 接线与单测；JDBC 实现可后续替换。 */
@Repository
@Primary
public class InMemoryCaseAnalysisQualityReportRepository implements CaseAnalysisQualityReportRepository {

    private final ConcurrentHashMap<String, NodeQualityReport> byStepRunId = new ConcurrentHashMap<>();
    private final ConcurrentHashMap<String, CopyOnWriteArrayList<NodeQualityReport>> byRunId =
            new ConcurrentHashMap<>();

    @Override
    public void insert(NodeQualityReport report, String runId, String stepRunId) {
        if (report == null || stepRunId == null || stepRunId.isBlank()) {
            return;
        }
        byStepRunId.put(stepRunId, report);
        if (runId != null && !runId.isBlank()) {
            byRunId.computeIfAbsent(runId, k -> new CopyOnWriteArrayList<>()).add(report);
        }
    }

    @Override
    public Optional<NodeQualityReport> findByStepRunId(String stepRunId) {
        if (stepRunId == null || stepRunId.isBlank()) {
            return Optional.empty();
        }
        return Optional.ofNullable(byStepRunId.get(stepRunId));
    }

    @Override
    public List<NodeQualityReport> findByRunId(String runId) {
        if (runId == null || runId.isBlank()) {
            return List.of();
        }
        List<NodeQualityReport> list = byRunId.getOrDefault(runId, new CopyOnWriteArrayList<>());
        return new ArrayList<>(list);
    }

    /** 测试辅助。 */
    public void clear() {
        byStepRunId.clear();
        byRunId.clear();
    }

    public Map<String, NodeQualityReport> snapshotByStep() {
        return Map.copyOf(byStepRunId);
    }
}
