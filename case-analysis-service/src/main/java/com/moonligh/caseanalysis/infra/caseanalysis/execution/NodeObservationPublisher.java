package com.moonligh.caseanalysis.infra.caseanalysis.execution;

import com.moonligh.caseanalysis.analysis.execution.ExecutionTraceScope;
import com.moonligh.caseanalysis.domain.caseanalysis.model.NodeQualityReport;
import java.util.LinkedHashMap;
import java.util.Map;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

/** 写质量关联与评测关联，不计算业务结论、不发布成果。 */
@Component
public class NodeObservationPublisher {

    private final JdbcExecutionFactRepository repository;
    private final ExecutionTraceScope traceScope;

    public NodeObservationPublisher(
            JdbcExecutionFactRepository repository, ExecutionTraceScope traceScope) {
        this.repository = repository;
        this.traceScope = traceScope;
    }

    public void publishQuality(NodeQualityReport report) {
        if (report == null || traceScope == null || !traceScope.writeEnabled()) {
            return;
        }
        ExecutionTraceScope.Handle handle = traceScope.current();
        if (!StringUtils.hasText(handle.runId())) {
            return;
        }
        String status = report.passed() ? "PASS" : "WARN";
        Map<String, Object> detail = new LinkedHashMap<>();
        detail.put("nodeCode", report.getNodeCode());
        detail.put("qualityStatus", report.getStatus() == null ? null : report.getStatus().name());
        if (report.getCriticalDefects() != null) {
            detail.put("defectCount", report.getCriticalDefects().size());
        }
        repository.insertQualityCheck(
                handle.runId(),
                handle.spanId(),
                handle.tenantId(),
                handle.sessionId(),
                report.getNodeCode(),
                "NODE_QUALITY",
                status,
                handle.runId(),
                null,
                detail);
    }

    public void publishCheck(String ruleId, String status, String evidenceRef, String repairTarget) {
        if (traceScope == null || !traceScope.writeEnabled()) {
            return;
        }
        ExecutionTraceScope.Handle handle = traceScope.current();
        if (!StringUtils.hasText(handle.runId())) {
            return;
        }
        repository.insertQualityCheck(
                handle.runId(),
                handle.spanId(),
                handle.tenantId(),
                handle.sessionId(),
                nvl(handle.action()),
                ruleId,
                status,
                evidenceRef,
                repairTarget,
                Map.of());
    }

    public void publishP11(String ruleId, String status, String repairTarget) {
        if (traceScope == null || !traceScope.writeEnabled()) {
            return;
        }
        ExecutionTraceScope.Handle handle = traceScope.current();
        if (!StringUtils.hasText(handle.runId())) {
            return;
        }
        repository.insertQualityCheck(
                handle.runId(),
                handle.spanId(),
                handle.tenantId(),
                handle.sessionId(),
                "P11",
                ruleId,
                status,
                handle.runId(),
                repairTarget,
                Map.of("publisher", "P11SafetyGate"));
    }

    private static String nvl(String value) {
        return StringUtils.hasText(value) ? value : "UNKNOWN";
    }
}
