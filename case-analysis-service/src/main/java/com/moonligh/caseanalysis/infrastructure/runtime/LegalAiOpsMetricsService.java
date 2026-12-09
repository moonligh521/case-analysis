package com.moonligh.caseanalysis.infrastructure.runtime;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

/**
 * 运营看板指标：只使用低基数标签（aggregate_type/capability/stage/outcome）。
 * 禁止把 aggregate_id 或正文作为标签。
 */
@Service
public class LegalAiOpsMetricsService {

    private final JdbcTemplate jdbc;
    private final PlatformExecutionProperties properties;

    @Autowired
    public LegalAiOpsMetricsService(ObjectProvider<JdbcTemplate> jdbcTemplate, PlatformExecutionProperties properties) {
        this(jdbcTemplate == null ? null : jdbcTemplate.getIfAvailable(), properties);
    }

    LegalAiOpsMetricsService(JdbcTemplate jdbc, PlatformExecutionProperties properties) {
        this.jdbc = jdbc;
        this.properties = properties == null ? new PlatformExecutionProperties() : properties;
    }

    public Map<String, Object> dashboard(String tenantId) {
        if (!properties.isReadEnabled()) {
            throw new IllegalStateException("platform-execution-read 未开启");
        }
        String tenant = StringUtils.hasText(tenantId) ? tenantId : "demo-tenant";
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("tenantId", tenant);
        out.put("labelsPolicy", "aggregate_type,capability_code,stage_code,release_bundle_id,outcome");
        out.put("forbiddenLabels", List.of("aggregate_id", "body", "user_text"));
        if (jdbc == null) {
            out.put("available", false);
            out.put("runOutcomes", List.of());
            out.put("stageOutcomes", List.of());
            out.put("qualityBlocks", List.of());
            out.put("bundleIncidents", List.of());
            out.put("toolDecisions", List.of());
            out.put("runLatencyMs", List.of());
            out.put("reviewOutcomes", List.of());
            return out;
        }
        out.put("available", true);
        try {
            out.put(
                    "runOutcomes",
                    jdbc.queryForList(
                            """
                            SELECT aggregate_type, stage_code, status AS outcome, COUNT(*) AS cnt
                              FROM legal_ai_execution_run
                             WHERE tenant_id=?
                             GROUP BY aggregate_type, stage_code, status
                            """,
                            tenant));
            out.put(
                    "stageOutcomes",
                    jdbc.queryForList(
                            """
                            SELECT aggregate_type, stage_code, status AS outcome, COUNT(*) AS cnt
                              FROM legal_ai_execution_span
                             WHERE tenant_id=?
                             GROUP BY aggregate_type, stage_code, status
                            """,
                            tenant));
            out.put(
                    "qualityBlocks",
                    jdbc.queryForList(
                            """
                            SELECT aggregate_type, severity AS outcome, COUNT(*) AS cnt
                              FROM legal_ai_quality_finding
                             WHERE tenant_id=?
                             GROUP BY aggregate_type, severity
                            """,
                            tenant));
            out.put(
                    "toolDecisions",
                    jdbc.queryForList(
                            """
                            SELECT aggregate_type, tool_code, decision AS outcome, COUNT(*) AS cnt
                              FROM legal_ai_tool_invocation
                             WHERE tenant_id=?
                             GROUP BY aggregate_type, tool_code, decision
                            """,
                            tenant));
            out.put(
                    "runLatencyMs",
                    jdbc.queryForList(
                            """
                            SELECT aggregate_type, stage_code,
                                   ROUND(AVG(TIMESTAMPDIFF(MICROSECOND, started_at, finished_at))/1000) AS avg_ms,
                                   COUNT(*) AS cnt
                              FROM legal_ai_execution_run
                             WHERE tenant_id=? AND started_at IS NOT NULL AND finished_at IS NOT NULL
                             GROUP BY aggregate_type, stage_code
                            """,
                            tenant));
            out.put(
                    "reviewOutcomes",
                    jdbc.queryForList(
                            """
                            SELECT aggregate_type, status AS outcome, COUNT(*) AS cnt
                              FROM legal_ai_review_task
                             WHERE tenant_id=?
                             GROUP BY aggregate_type, status
                            """,
                            tenant));
            out.put(
                    "bundleIncidents",
                    jdbc.queryForList(
                            """
                            SELECT capability_code, status AS outcome, COUNT(*) AS cnt
                              FROM legal_ai_release_incident
                             WHERE tenant_id=?
                             GROUP BY capability_code, status
                            """,
                            tenant));
        } catch (RuntimeException observationFailure) {
            out.put("available", false);
            out.put("error", observationFailure.getMessage());
            out.put("runOutcomes", List.of());
            out.put("stageOutcomes", List.of());
            out.put("qualityBlocks", List.of());
            out.put("bundleIncidents", List.of());
            out.put("toolDecisions", List.of());
            out.put("runLatencyMs", List.of());
            out.put("reviewOutcomes", List.of());
        }
        return out;
    }
}
