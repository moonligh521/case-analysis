package com.moonligh.caseanalysis.infra.caseanalysis.execution;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.moonligh.caseanalysis.analysis.CaseNodeRun;
import com.moonligh.caseanalysis.analysis.NodeRunCommand;
import com.moonligh.caseanalysis.analysis.RunOutcome;
import com.moonligh.caseanalysis.analysis.execution.ExecutionObservabilityProperties;
import com.moonligh.caseanalysis.analysis.execution.ExecutionTraceScope;
import com.moonligh.caseanalysis.analysis.execution.PromptExecutionManifest;
import java.sql.Timestamp;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import lombok.extern.slf4j.Slf4j;
import org.springframework.dao.DataAccessException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;
import org.springframework.util.StringUtils;

/** Trace/Run/Span/Tool/Quality/Manifest 追加写入。表缺失时降级为不可用，不阻断主链。 */
@Slf4j
@Repository
public class JdbcExecutionFactRepository {

    private final JdbcTemplate jdbc;
    private final ObjectMapper objectMapper;
    private final ExecutionObservabilityProperties properties;
    private volatile boolean available = true;

    public JdbcExecutionFactRepository(
            JdbcTemplate jdbc,
            ObjectMapper objectMapper,
            ExecutionObservabilityProperties properties) {
        this.jdbc = jdbc;
        this.objectMapper = objectMapper == null ? new ObjectMapper() : objectMapper;
        this.properties = properties == null ? new ExecutionObservabilityProperties() : properties;
    }

    public boolean available() {
        return available && properties.isWriteEnabled();
    }

    public void touchTrace(ExecutionTraceScope.Handle handle) {
        // Trace 身份存在于 run.trace_id；无独立主表，避免第二套状态机。
    }

    public String ensureRun(NodeRunCommand command) {
        if (command == null || !StringUtils.hasText(command.sessionId())) {
            return null;
        }
        try {
            Optional<CaseNodeRun> active = findActive(
                    command.tenantId(), command.sessionId(), command.nodeCode(), command.targetRef(), command.inputRevision());
            if (active.isPresent()) {
                return active.get().runId();
            }
            Instant now = Instant.now();
            String runId = UUID.randomUUID().toString().replace("-", "");
            String tenant = firstNonBlank(command.tenantId(), properties.getDefaultTenantId());
            String idempotency = idempotencyKey(command);
            jdbc.update(
                    """
                    INSERT INTO legal_case_analysis_execution_run
                      (run_id,trace_id,parent_run_id,tenant_id,owner_id,session_id,action_id,node_code,
                       target_type,target_ref,input_revision,status,attempt_no,lease_expire_at,queued_at,
                       prompt_manifest_hash,model_policy_hash,idempotency_key)
                    VALUES (?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?)
                    """,
                    runId,
                    command.traceId(),
                    command.parentRunId(),
                    tenant,
                    command.ownerId(),
                    command.sessionId(),
                    command.actionId(),
                    command.nodeCode(),
                    command.targetType(),
                    command.targetRef(),
                    command.inputRevision(),
                    CaseNodeRun.QUEUED,
                    1,
                    timestamp(now.plusSeconds(1200)),
                    timestamp(now),
                    null,
                    null,
                    idempotency);
            return runId;
        } catch (DataAccessException e) {
            if (isDuplicate(e)) {
                return findActive(
                        command.tenantId(), command.sessionId(), command.nodeCode(), command.targetRef(), command.inputRevision())
                        .map(CaseNodeRun::runId)
                        .orElse(null);
            }
            markUnavailable(e);
            return null;
        }
    }

    public void insertExisting(CaseNodeRun run, NodeRunCommand command) {
        if (run == null) {
            return;
        }
        try {
            jdbc.update(
                    """
                    INSERT INTO legal_case_analysis_execution_run
                      (run_id,trace_id,parent_run_id,tenant_id,owner_id,session_id,action_id,node_code,
                       target_type,target_ref,input_revision,status,attempt_no,lease_expire_at,queued_at,
                       started_at,finished_at,error_code,error_message,output_object_ref,metrics_json,idempotency_key)
                    VALUES (?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?)
                    ON DUPLICATE KEY UPDATE
                      status=VALUES(status), started_at=VALUES(started_at), finished_at=VALUES(finished_at),
                      error_code=VALUES(error_code), error_message=VALUES(error_message),
                      output_object_ref=VALUES(output_object_ref), metrics_json=VALUES(metrics_json),
                      update_dt=CURRENT_TIMESTAMP(3)
                    """,
                    run.runId(),
                    command == null ? null : command.traceId(),
                    run.parentRunId(),
                    firstNonBlank(command == null ? null : command.tenantId(), properties.getDefaultTenantId()),
                    command == null ? null : command.ownerId(),
                    run.sessionId(),
                    command == null ? null : command.actionId(),
                    run.nodeCode(),
                    run.targetType(),
                    run.targetRef(),
                    run.inputRevision(),
                    run.status(),
                    run.attemptNo(),
                    timestamp(run.leaseExpireAt()),
                    timestamp(run.startedAt() == null ? Instant.now() : run.startedAt()),
                    timestamp(run.startedAt()),
                    timestamp(run.finishedAt()),
                    run.errorCode(),
                    run.errorMessage(),
                    run.outputRef(),
                    json(run.metrics()),
                    command == null ? run.runId() : firstNonBlank(idempotencyKey(command), run.runId()));
        } catch (DataAccessException e) {
            markUnavailable(e);
        }
    }

    public boolean claim(String runId, Duration lease) {
        try {
            Instant now = Instant.now();
            Duration used = lease == null || lease.isZero() || lease.isNegative() ? Duration.ofMinutes(20) : lease;
            int n = jdbc.update(
                    """
                    UPDATE legal_case_analysis_execution_run
                       SET status=?, started_at=IFNULL(started_at, ?), lease_expire_at=?, update_dt=CURRENT_TIMESTAMP(3)
                     WHERE run_id=? AND status=? AND tenant_id=?
                    """,
                    CaseNodeRun.RUNNING,
                    timestamp(now),
                    timestamp(now.plus(used)),
                    runId,
                    CaseNodeRun.QUEUED,
                    requiredTenant());
            return n > 0;
        } catch (DataAccessException e) {
            markUnavailable(e);
            return false;
        }
    }

    public void heartbeat(String runId) {
        try {
            jdbc.update(
                    """
                    UPDATE legal_case_analysis_execution_run
                       SET lease_expire_at=?, update_dt=CURRENT_TIMESTAMP(3)
                     WHERE run_id=? AND status=? AND tenant_id=?
                    """,
                    timestamp(Instant.now().plus(Duration.ofMinutes(20))),
                    runId,
                    CaseNodeRun.RUNNING,
                    requiredTenant());
        } catch (DataAccessException e) {
            markUnavailable(e);
        }
    }

    public void complete(String runId, RunOutcome outcome) {
        try {
            Instant now = Instant.now();
            String status = outcome == null || outcome.status() == null ? CaseNodeRun.SUCCEEDED : outcome.status();
            jdbc.update(
                    """
                    UPDATE legal_case_analysis_execution_run
                       SET status=?, finished_at=?, lease_expire_at=NULL, error_code=?, error_message=?,
                           output_object_ref=?, metrics_json=?, idempotency_key=NULL,
                           update_dt=CURRENT_TIMESTAMP(3)
                     WHERE run_id=? AND tenant_id=?
                    """,
                    status,
                    timestamp(now),
                    outcome == null ? null : outcome.errorCode(),
                    outcome == null ? null : outcome.errorMessage(),
                    outcome == null ? null : outcome.outputRef(),
                    json(outcome == null ? Map.of() : outcome.metrics()),
                    runId,
                    requiredTenant());
        } catch (DataAccessException e) {
            markUnavailable(e);
        }
    }

    public int recoverExpiredRuns() {
        try {
            return jdbc.update(
                    """
                    UPDATE legal_case_analysis_execution_run
                       SET status=?, finished_at=CURRENT_TIMESTAMP(3), lease_expire_at=NULL, error_code='LEASE_EXPIRED',
                           idempotency_key=NULL, update_dt=CURRENT_TIMESTAMP(3)
                     WHERE status IN (?,?) AND lease_expire_at IS NOT NULL AND lease_expire_at < CURRENT_TIMESTAMP(3)
                    """,
                    CaseNodeRun.FAILED_STALE, CaseNodeRun.QUEUED, CaseNodeRun.RUNNING);
        } catch (DataAccessException e) {
            markUnavailable(e);
            return 0;
        }
    }

    public Optional<CaseNodeRun> findByRunId(String runId) {
        if (!StringUtils.hasText(runId)) {
            return Optional.empty();
        }
        try {
            List<CaseNodeRun> rows = jdbc.query(
                    """
                    SELECT run_id,session_id,parent_run_id,node_code,target_type,target_ref,input_revision,status,
                           attempt_no,lease_expire_at,started_at,finished_at,error_code,error_message,output_object_ref,metrics_json
                      FROM legal_case_analysis_execution_run
                     WHERE run_id=? AND tenant_id=?
                    """,
                    (rs, n) -> mapRun(rs),
                    runId,
                    requiredTenant());
            return rows.stream().findFirst();
        } catch (DataAccessException e) {
            markUnavailable(e);
            return Optional.empty();
        }
    }

    public Optional<Map<String, Object>> findRunMap(String runId) {
        try {
            List<Map<String, Object>> rows = jdbc.queryForList(
                    """
                    SELECT * FROM legal_case_analysis_execution_run
                     WHERE run_id=? AND tenant_id=?
                    """,
                    runId,
                    requiredTenant());
            return rows.isEmpty() ? Optional.empty() : Optional.of(rows.get(0));
        } catch (DataAccessException e) {
            markUnavailable(e);
            return Optional.empty();
        }
    }

    public List<CaseNodeRun> findBySession(String sessionId) {
        try {
            return jdbc.query(
                    """
                    SELECT run_id,session_id,parent_run_id,node_code,target_type,target_ref,input_revision,status,
                           attempt_no,lease_expire_at,started_at,finished_at,error_code,error_message,output_object_ref,metrics_json
                      FROM legal_case_analysis_execution_run
                     WHERE session_id=? AND tenant_id=?
                     ORDER BY queued_at
                    """,
                    (rs, n) -> mapRun(rs),
                    sessionId,
                    requiredTenant());
        } catch (DataAccessException e) {
            markUnavailable(e);
            return List.of();
        }
    }

    public List<Map<String, Object>> findRunsByTrace(String traceId) {
        try {
            return jdbc.queryForList(
                    """
                    SELECT * FROM legal_case_analysis_execution_run
                     WHERE trace_id=? AND tenant_id=?
                     ORDER BY queued_at
                    """,
                    traceId,
                    requiredTenant());
        } catch (DataAccessException e) {
            markUnavailable(e);
            return List.of();
        }
    }

    public List<Map<String, Object>> findSpans(String runId) {
        try {
            return jdbc.queryForList(
                    """
                    SELECT * FROM legal_case_analysis_execution_span
                     WHERE run_id=? AND tenant_id=?
                     ORDER BY sequence_no
                    """,
                    runId,
                    requiredTenant());
        } catch (DataAccessException e) {
            markUnavailable(e);
            return List.of();
        }
    }

    public List<Map<String, Object>> findTools(String runId) {
        try {
            return jdbc.queryForList(
                    """
                    SELECT * FROM legal_case_analysis_tool_invocation
                     WHERE run_id=? AND tenant_id=?
                     ORDER BY create_dt
                    """,
                    runId,
                    requiredTenant());
        } catch (DataAccessException e) {
            markUnavailable(e);
            return List.of();
        }
    }

    public List<Map<String, Object>> findQuality(String runId) {
        try {
            return jdbc.queryForList(
                    """
                    SELECT * FROM legal_case_analysis_quality_check
                     WHERE run_id=? AND tenant_id=?
                     ORDER BY create_dt
                    """,
                    runId,
                    requiredTenant());
        } catch (DataAccessException e) {
            markUnavailable(e);
            return List.of();
        }
    }

    public Optional<Map<String, Object>> findManifest(String runId) {
        try {
            List<Map<String, Object>> rows = jdbc.queryForList(
                    """
                    SELECT * FROM legal_case_analysis_prompt_manifest
                     WHERE run_id=? AND tenant_id=?
                     ORDER BY resolved_at DESC
                    """,
                    runId,
                    requiredTenant());
            return rows.isEmpty() ? Optional.empty() : Optional.of(rows.get(0));
        } catch (DataAccessException e) {
            markUnavailable(e);
            return Optional.empty();
        }
    }

    public void insertSpan(
            String spanId,
            String runId,
            String parentSpanId,
            String tenantId,
            String sessionId,
            String stageCode,
            int sequence,
            String status,
            Instant startedAt,
            Instant finishedAt,
            String provider,
            String model,
            int attempt,
            boolean cacheHit,
            Map<String, Long> counters,
            String inputDigest,
            String outputDigest,
            String errorCode) {
        try {
            jdbc.update(
                    """
                    INSERT INTO legal_case_analysis_execution_span
                      (span_id,run_id,parent_span_id,tenant_id,session_id,stage_code,sequence_no,status,
                       started_at,finished_at,provider,model,attempt_no,cache_hit,counters_json,
                       input_digest,output_digest,error_code)
                    VALUES (?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?)
                    """,
                    spanId,
                    runId,
                    parentSpanId,
                    firstNonBlank(tenantId, requiredTenant()),
                    sessionId,
                    stageCode,
                    sequence,
                    status,
                    timestamp(startedAt),
                    timestamp(finishedAt),
                    provider,
                    model,
                    attempt,
                    cacheHit ? 1 : 0,
                    json(counters),
                    inputDigest,
                    outputDigest,
                    errorCode);
        } catch (DataAccessException e) {
            markUnavailable(e);
        }
    }

    public void insertTool(
            String invocationId,
            String runId,
            String spanId,
            String tenantId,
            String sessionId,
            String nodeCode,
            String connector,
            String tool,
            String endpoint,
            String requestDigest,
            String responseDigest,
            String argumentsSummaryJson,
            String transportStatus,
            Long elapsedMs,
            Integer candidateCount,
            Integer acceptedCount,
            Integer rejectedCount,
            String rejectCode) {
        try {
            jdbc.update(
                    """
                    INSERT INTO legal_case_analysis_tool_invocation
                      (invocation_id,run_id,span_id,tenant_id,session_id,node_code,connector,tool,endpoint,
                       request_digest,response_digest,arguments_summary_json,transport_status,elapsed_ms,
                       candidate_count,accepted_count,rejected_count,reject_code)
                    VALUES (?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?)
                    """,
                    invocationId,
                    runId,
                    spanId,
                    firstNonBlank(tenantId, requiredTenant()),
                    sessionId,
                    nodeCode,
                    connector,
                    tool,
                    endpoint,
                    requestDigest,
                    responseDigest,
                    argumentsSummaryJson,
                    transportStatus,
                    elapsedMs,
                    candidateCount,
                    acceptedCount,
                    rejectedCount,
                    rejectCode);
        } catch (DataAccessException e) {
            markUnavailable(e);
        }
    }

    public void insertQualityCheck(
            String runId,
            String spanId,
            String tenantId,
            String sessionId,
            String nodeCode,
            String ruleId,
            String status,
            String evidenceRef,
            String repairTarget,
            Map<String, Object> detail) {
        try {
            jdbc.update(
                    """
                    INSERT INTO legal_case_analysis_quality_check
                      (check_id,run_id,span_id,tenant_id,session_id,node_code,rule_id,status,evidence_ref,repair_target,detail_json)
                    VALUES (?,?,?,?,?,?,?,?,?,?,?)
                    """,
                    UUID.randomUUID().toString().replace("-", ""),
                    runId,
                    spanId,
                    firstNonBlank(tenantId, requiredTenant()),
                    sessionId,
                    nodeCode,
                    ruleId,
                    status,
                    evidenceRef,
                    repairTarget,
                    json(detail));
        } catch (DataAccessException e) {
            markUnavailable(e);
        }
    }

    public void saveManifest(ExecutionTraceScope.Handle handle, PromptExecutionManifest manifest) {
        try {
            jdbc.update(
                    """
                    INSERT INTO legal_case_analysis_prompt_manifest
                      (manifest_hash,tenant_id,session_id,run_id,action_id,node_code,p00_version,node_prompt_version,
                       overlay_ids,schema_hash,model_policy_hash,tool_policy_hash,route_result,model_name,resolved_at,payload_json)
                    VALUES (?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?)
                    ON DUPLICATE KEY UPDATE run_id=VALUES(run_id), resolved_at=VALUES(resolved_at)
                    """,
                    manifest.manifestHash(),
                    firstNonBlank(handle.tenantId(), requiredTenant()),
                    handle.sessionId(),
                    handle.runId(),
                    handle.actionId(),
                    manifest.nodeCode(),
                    manifest.p00Version(),
                    manifest.nodePromptVersion(),
                    manifest.overlayIds() == null ? null : String.join(",", manifest.overlayIds()),
                    manifest.schemaHash(),
                    manifest.modelPolicyHash(),
                    manifest.toolPolicyHash(),
                    manifest.routeResult(),
                    manifest.modelName(),
                    timestamp(manifest.resolvedAt()),
                    json(Map.of(
                            "model", nvl(manifest.modelName()),
                            "route", nvl(manifest.routeResult()))));
        } catch (DataAccessException e) {
            markUnavailable(e);
        }
    }

    public void updateRunHashes(String runId, String manifestHash, String modelPolicyHash) {
        try {
            jdbc.update(
                    """
                    UPDATE legal_case_analysis_execution_run
                       SET prompt_manifest_hash=?, model_policy_hash=?, update_dt=CURRENT_TIMESTAMP(3)
                     WHERE run_id=? AND tenant_id=?
                    """,
                    manifestHash,
                    modelPolicyHash,
                    runId,
                    requiredTenant());
        } catch (DataAccessException e) {
            markUnavailable(e);
        }
    }

    public List<Map<String, Object>> compareManifests(String manifestA, String manifestB) {
        try {
            return jdbc.queryForList(
                    """
                    SELECT m.manifest_hash, m.node_code, m.model_name, m.route_result, m.resolved_at,
                           r.status, r.node_code AS run_node, r.error_code
                      FROM legal_case_analysis_prompt_manifest m
                      LEFT JOIN legal_case_analysis_execution_run r ON r.run_id = m.run_id
                     WHERE m.manifest_hash IN (?,?) AND m.tenant_id=?
                    """,
                    manifestA,
                    manifestB,
                    requiredTenant());
        } catch (DataAccessException e) {
            markUnavailable(e);
            return List.of();
        }
    }

    private Optional<CaseNodeRun> findActive(
            String tenantId, String sessionId, String nodeCode, String targetRef, String inputRevision) {
        List<CaseNodeRun> rows = jdbc.query(
                """
                SELECT run_id,session_id,parent_run_id,node_code,target_type,target_ref,input_revision,status,
                       attempt_no,lease_expire_at,started_at,finished_at,error_code,error_message,output_object_ref,metrics_json
                  FROM legal_case_analysis_execution_run
                 WHERE tenant_id=? AND session_id=? AND node_code=? AND IFNULL(target_ref,'')=IFNULL(?,'')
                   AND IFNULL(input_revision,'')=IFNULL(?,'') AND status IN (?,?)
                """,
                (rs, n) -> mapRun(rs),
                firstNonBlank(tenantId, requiredTenant()),
                sessionId,
                nodeCode,
                targetRef,
                inputRevision,
                CaseNodeRun.QUEUED,
                CaseNodeRun.RUNNING);
        return rows.stream().findFirst();
    }

    private CaseNodeRun mapRun(java.sql.ResultSet rs) throws java.sql.SQLException {
        return new CaseNodeRun(
                rs.getString("run_id"),
                rs.getString("session_id"),
                rs.getString("parent_run_id"),
                rs.getString("node_code"),
                rs.getString("target_type"),
                rs.getString("target_ref"),
                rs.getString("input_revision"),
                rs.getString("status"),
                rs.getInt("attempt_no"),
                instant(rs.getTimestamp("lease_expire_at")),
                instant(rs.getTimestamp("started_at")),
                instant(rs.getTimestamp("finished_at")),
                rs.getString("error_code"),
                rs.getString("error_message"),
                rs.getString("output_object_ref"),
                readMap(rs.getString("metrics_json")));
    }

    private Map<String, Object> readMap(String raw) {
        if (!StringUtils.hasText(raw)) {
            return Map.of();
        }
        try {
            @SuppressWarnings("unchecked")
            Map<String, Object> value = objectMapper.readValue(raw, Map.class);
            return value;
        } catch (Exception e) {
            return Map.of();
        }
    }

    private String json(Object value) {
        if (value == null) {
            return null;
        }
        try {
            return objectMapper.writeValueAsString(value);
        } catch (Exception e) {
            return null;
        }
    }

    private static Timestamp timestamp(Instant instant) {
        return instant == null ? null : Timestamp.from(instant);
    }

    private static Instant instant(Timestamp timestamp) {
        return timestamp == null ? null : timestamp.toInstant();
    }

    private String requiredTenant() {
        String tenant = com.moonligh.caseanalysis.common.core.context.TenantContext.current().tenantId();
        return firstNonBlank(tenant, properties.getDefaultTenantId());
    }

    private static String idempotencyKey(NodeRunCommand command) {
        if (command == null) {
            return null;
        }
        return String.join("|",
                nvl(command.tenantId()),
                nvl(command.sessionId()),
                nvl(command.actionId()),
                nvl(command.nodeCode()),
                nvl(command.inputRevision()),
                nvl(command.targetRef()));
    }

    private static String firstNonBlank(String a, String b) {
        return StringUtils.hasText(a) ? a : b;
    }

    private static String nvl(String value) {
        return value == null ? "" : value;
    }

    private void markUnavailable(DataAccessException e) {
        String msg = e.getMostSpecificCause() == null ? e.getMessage() : e.getMostSpecificCause().getMessage();
        if (isDuplicate(e)) {
            log.warn("执行事实幂等冲突，保留写入能力: {}", msg);
            return;
        }
        available = false;
        log.warn("执行事实表不可用，观测双写降级: {}", msg);
    }

    private static boolean isDuplicate(DataAccessException e) {
        String msg = e.getMostSpecificCause() == null ? "" : String.valueOf(e.getMostSpecificCause().getMessage());
        String lower = msg.toLowerCase();
        return lower.contains("duplicate") || lower.contains("unique");
    }
}
