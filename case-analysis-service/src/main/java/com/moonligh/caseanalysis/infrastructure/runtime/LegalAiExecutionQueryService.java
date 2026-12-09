package com.moonligh.caseanalysis.infrastructure.runtime;

import com.moonligh.consult.framework.runtime.contract.AggregateTypes;
import com.moonligh.consult.framework.runtime.evaluation.EvaluationPort;
import com.moonligh.consult.framework.runtime.evaluation.EvaluationRun;
import com.moonligh.consult.framework.runtime.execution.ExecutionRunView;
import com.moonligh.consult.framework.runtime.execution.ExecutionTracePort;
import com.moonligh.consult.framework.runtime.execution.SpanHandle;
import com.moonligh.consult.framework.runtime.governance.ReleaseGovernancePort;
import com.moonligh.consult.framework.runtime.quality.QualityFinding;
import com.moonligh.consult.framework.runtime.quality.QualityFindingPort;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

/**
 * 统一读路径：按 aggregate_type 分流案情/文书/分身/合同审核。
 * 只读平台 Port；不改领域发布资格。
 */
@Service
public class LegalAiExecutionQueryService {

    private final ExecutionTracePort executionTracePort;
    private final QualityFindingPort qualityFindingPort;
    private final EvaluationPort evaluationPort;
    private final ReleaseGovernancePort releaseGovernancePort;
    private final PlatformExecutionProperties properties;

    public LegalAiExecutionQueryService(
            ExecutionTracePort executionTracePort,
            QualityFindingPort qualityFindingPort,
            EvaluationPort evaluationPort,
            ReleaseGovernancePort releaseGovernancePort,
            PlatformExecutionProperties properties) {
        this.executionTracePort = executionTracePort;
        this.qualityFindingPort = qualityFindingPort;
        this.evaluationPort = evaluationPort;
        this.releaseGovernancePort = releaseGovernancePort;
        this.properties = properties == null ? new PlatformExecutionProperties() : properties;
    }

    public Optional<Map<String, Object>> findRun(String runId) {
        requireRead(runId);
        if (executionTracePort == null) {
            return Optional.empty();
        }
        return executionTracePort.findByRunId(runId).map(this::toRunMap);
    }

    public List<Map<String, Object>> findByAggregate(String tenantId, String aggregateType, String aggregateId) {
        requireRead(aggregateId);
        AggregateTypes.requireKnown(aggregateType);
        if (executionTracePort == null) {
            return List.of();
        }
        String tenant = StringUtils.hasText(tenantId) ? tenantId : "demo-tenant";
        return executionTracePort.findByAggregate(tenant, aggregateType, aggregateId).stream()
                .map(this::toRunMap)
                .toList();
    }

    public Map<String, Object> runDetail(String runId) {
        requireRead(runId);
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("runId", runId);
        out.put("source", "PLATFORM");
        Optional<ExecutionRunView> run =
                executionTracePort == null ? Optional.empty() : executionTracePort.findByRunId(runId);
        if (run.isEmpty()) {
            out.put("found", false);
            return out;
        }
        out.put("found", true);
        out.put("run", toRunMap(run.get()));
        out.put("spans", run.get().spans() == null ? List.of() : run.get().spans().stream().map(this::toSpanMap).toList());
        out.put(
                "qualityFindings",
                qualityFindingPort == null ? List.of() : qualityFindingPort.findByRunId(runId));
        if (evaluationPort != null && run.get().context() != null && run.get().context().aggregate() != null) {
            var agg = run.get().context().aggregate();
            List<EvaluationRun> evals =
                    evaluationPort.findByAggregate(agg.tenantId(), agg.aggregateType(), agg.aggregateId());
            out.put("evaluations", evals);
        } else {
            out.put("evaluations", List.of());
        }
        String bundleId = run.get().context().releaseBundleId();
        if (releaseGovernancePort != null && StringUtils.hasText(bundleId)) {
            out.put("releaseBundle", releaseGovernancePort.findById(bundleId).orElse(null));
        } else {
            out.put("releaseBundle", null);
        }
        return out;
    }

    private Map<String, Object> toRunMap(ExecutionRunView view) {
        Map<String, Object> map = new LinkedHashMap<>();
        if (view == null || view.context() == null) {
            return map;
        }
        var ctx = view.context();
        map.put("runId", ctx.runId());
        map.put("traceId", ctx.traceId());
        map.put("tenantId", ctx.aggregate() == null ? null : ctx.aggregate().tenantId());
        map.put("aggregateType", ctx.aggregate() == null ? null : ctx.aggregate().aggregateType());
        map.put("aggregateId", ctx.aggregate() == null ? null : ctx.aggregate().aggregateId());
        map.put("stageCode", ctx.stageCode());
        map.put("releaseBundleId", ctx.releaseBundleId());
        map.put("status", view.status() == null ? null : view.status().name());
        map.put("attemptNo", view.attemptNo());
        map.put("spanCount", view.spans() == null ? 0 : view.spans().size());
        return map;
    }

    private Map<String, Object> toSpanMap(SpanHandle span) {
        Map<String, Object> map = new LinkedHashMap<>();
        if (span == null) {
            return map;
        }
        map.put("spanId", span.spanId());
        map.put("runId", span.runId());
        map.put("stageCode", span.stageCode());
        map.put("sequence", span.sequence());
        map.put("status", span.status() == null ? null : span.status().name());
        return map;
    }

    private void requireRead(String id) {
        if (!properties.isReadEnabled()) {
            throw new IllegalStateException("platform-execution-read 未开启");
        }
        if (!StringUtils.hasText(id)) {
            throw new IllegalArgumentException("id 不能为空");
        }
    }
}
