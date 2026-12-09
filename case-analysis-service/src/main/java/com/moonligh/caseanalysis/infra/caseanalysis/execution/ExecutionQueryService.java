package com.moonligh.caseanalysis.infra.caseanalysis.execution;

import com.moonligh.caseanalysis.analysis.execution.ExecutionObservabilityProperties;
import com.moonligh.caseanalysis.common.core.context.TenantContext;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

/** 调试查询：瀑布图 → 对象版本 → Prompt 清单 → 工具 → 质量。禁止仅凭 runId 跨租户读取。 */
@Service
public class ExecutionQueryService {

    private final JdbcExecutionFactRepository repository;
    private final ExecutionObservabilityProperties properties;

    public ExecutionQueryService(
            JdbcExecutionFactRepository repository, ExecutionObservabilityProperties properties) {
        this.repository = repository;
        this.properties = properties;
    }

    public Map<String, Object> trace(String traceId) {
        requireRead(traceId);
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("traceId", traceId);
        out.put("tenantId", requiredTenant());
        out.put("runs", repository.findRunsByTrace(traceId));
        return out;
    }

    public Map<String, Object> run(String runId) {
        requireRead(runId);
        Map<String, Object> row = repository.findRunMap(runId)
                .orElseThrow(() -> new IllegalArgumentException("运行不存在或无权访问"));
        return row;
    }

    public List<Map<String, Object>> spans(String runId) {
        requireRead(runId);
        return repository.findSpans(runId);
    }

    public Map<String, Object> quality(String runId) {
        requireRead(runId);
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("runId", runId);
        out.put("checks", repository.findQuality(runId));
        out.put("manifest", repository.findManifest(runId).orElse(null));
        return out;
    }

    public Map<String, Object> evidence(String runId) {
        requireRead(runId);
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("runId", runId);
        out.put("tools", repository.findTools(runId));
        out.put("checks", repository.findQuality(runId));
        return out;
    }

    public Map<String, Object> compare(String manifestA, String manifestB) {
        requireRead(manifestA);
        if (!StringUtils.hasText(manifestB)) {
            throw new IllegalArgumentException("manifestB 不能为空");
        }
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("manifestA", manifestA);
        out.put("manifestB", manifestB);
        out.put("rows", repository.compareManifests(manifestA, manifestB));
        return out;
    }

    private void requireRead(String id) {
        if (!properties.isReadEnabled()) {
            throw new IllegalStateException("execution-trace-read 未开启");
        }
        if (!StringUtils.hasText(id)) {
            throw new IllegalArgumentException("id 不能为空");
        }
        if (!StringUtils.hasText(requiredTenant())) {
            throw new IllegalArgumentException("缺少 tenant 上下文，禁止仅凭 runId 读取");
        }
    }

    private String requiredTenant() {
        String tenant = TenantContext.current().tenantId();
        return StringUtils.hasText(tenant) ? tenant : properties.getDefaultTenantId();
    }
}
