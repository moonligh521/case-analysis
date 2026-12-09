package com.moonligh.caseanalysis.infrastructure.runtime.jdbc;

import com.moonligh.consult.framework.runtime.contract.AggregateRef;
import com.moonligh.consult.framework.runtime.contract.ArtifactClassification;
import com.moonligh.consult.framework.runtime.contract.ExecutionContext;
import com.moonligh.consult.framework.runtime.contract.RunStatus;
import com.moonligh.consult.framework.runtime.contract.SpanStatus;
import com.moonligh.consult.framework.runtime.execution.ArtifactReceipt;
import com.moonligh.consult.framework.runtime.execution.ExecutionRunView;
import com.moonligh.consult.framework.runtime.execution.ExecutionTracePort;
import com.moonligh.consult.framework.runtime.execution.PromptManifestReceipt;
import com.moonligh.consult.framework.runtime.execution.RunOutcome;
import com.moonligh.consult.framework.runtime.execution.SpanHandle;
import com.moonligh.consult.framework.runtime.execution.SpanOutcome;
import com.moonligh.consult.framework.runtime.execution.StartRunCommand;
import com.moonligh.consult.framework.runtime.execution.StartSpanCommand;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.jdbc.core.JdbcTemplate;

/**
 * 旁路 JDBC 实现。基础设施异常只告警，不向领域抛出。
 */
public final class JdbcExecutionTracePort implements ExecutionTracePort {

    public static final String OBSERVATION_UNAVAILABLE = "platform_observation_unavailable";

    private static final Logger log = LoggerFactory.getLogger(JdbcExecutionTracePort.class);

    private final JdbcTemplate jdbc;

    public JdbcExecutionTracePort(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public ExecutionContext startRun(StartRunCommand command) {
        ExecutionContext context = contextOf(command);
        if (jdbc == null) {
            return context;
        }
        try {
            if (hasText(command.idempotencyKey())) {
                Optional<ExecutionRunView> existing = findByIdempotencyKey(
                        command.aggregate().tenantId(),
                        command.aggregate().aggregateType(),
                        command.idempotencyKey());
                if (existing.isPresent()) {
                    return existing.get().context();
                }
            }
            insertRun(context, RunStatus.RUNNING);
        } catch (DuplicateKeyException duplicate) {
            Optional<ExecutionRunView> existing = findByIdempotencyKey(
                    command.aggregate().tenantId(),
                    command.aggregate().aggregateType(),
                    command.idempotencyKey());
            if (existing.isPresent()) {
                return existing.get().context();
            }
        } catch (RuntimeException observationFailure) {
            warn("startRun", context.runId(), observationFailure);
        }
        return context;
    }

    @Override
    public SpanHandle startSpan(ExecutionContext context, StartSpanCommand command) {
        String spanId = newId();
        SpanHandle handle = new SpanHandle(
                spanId,
                context.runId(),
                command.parentSpanId(),
                0,
                command.stageCode(),
                SpanStatus.STARTED,
                context);
        insertSpan(handle, Instant.now());
        return handle;
    }

    @Override
    public void finishSpan(SpanHandle span, SpanOutcome outcome) {
        updateSpan(
                span,
                outcome == null ? SpanStatus.SUCCEEDED : outcome.status(),
                outcome == null ? null : outcome.errorCode(),
                Instant.now());
    }

    @Override
    public void finishRun(ExecutionContext context, RunOutcome outcome) {
        if (jdbc == null || context == null) {
            return;
        }
        try {
            jdbc.update(
                    """
                    UPDATE legal_ai_execution_run
                       SET status=?, error_code=?, error_message=?, finished_at=?
                     WHERE run_id=?
                    """,
                    outcome == null ? RunStatus.SUCCEEDED.name() : outcome.status().name(),
                    outcome == null ? null : outcome.errorCode(),
                    outcome == null ? null : truncate(outcome.errorMessage()),
                    timestamp(Instant.now()),
                    context.runId());
        } catch (RuntimeException observationFailure) {
            warn("finishRun", context.runId(), observationFailure);
        }
    }

    @Override
    public void recordArtifact(ExecutionContext context, ArtifactReceipt artifact) {
        if (jdbc == null || context == null || artifact == null) {
            return;
        }
        try {
            jdbc.update(
                    """
                    INSERT INTO legal_ai_execution_artifact
                      (artifact_id, run_id, tenant_id, aggregate_type, aggregate_id, artifact_type,
                       classification, object_ref, content_hash, schema_version, producer_run_id, create_dt)
                    VALUES (?,?,?,?,?,?,?,?,?,?,?,?)
                    """,
                    artifact.artifactId(),
                    context.runId(),
                    context.aggregate().tenantId(),
                    context.aggregate().aggregateType(),
                    context.aggregate().aggregateId(),
                    artifact.artifactType(),
                    (artifact.classification() == null
                            ? ArtifactClassification.INTERNAL
                            : artifact.classification()).name(),
                    artifact.objectRef(),
                    artifact.contentHash(),
                    artifact.schemaVersion(),
                    artifact.producerRunId(),
                    timestamp(Instant.now()));
        } catch (RuntimeException observationFailure) {
            warn("recordArtifact", context.runId(), observationFailure);
        }
    }

    @Override
    public void recordPromptManifest(ExecutionContext context, PromptManifestReceipt manifest) {
        if (jdbc == null || context == null || manifest == null) {
            return;
        }
        try {
            jdbc.update(
                    """
                    INSERT INTO legal_ai_prompt_manifest
                      (run_id, manifest_hash, tenant_id, aggregate_type, aggregate_id, release_bundle_id,
                       component_versions_json, schema_hash, tool_policy_hash, create_dt)
                    VALUES (?,?,?,?,?,?,?,?,?,?)
                    """,
                    context.runId(),
                    manifest.manifestHash(),
                    context.aggregate().tenantId(),
                    context.aggregate().aggregateType(),
                    context.aggregate().aggregateId(),
                    manifest.releaseBundleId(),
                    manifest.componentVersionsJson(),
                    manifest.schemaHash(),
                    manifest.toolPolicyHash(),
                    timestamp(Instant.now()));
        } catch (RuntimeException observationFailure) {
            warn("recordPromptManifest", context.runId(), observationFailure);
        }
    }

    @Override
    public Optional<ExecutionRunView> findByIdempotencyKey(String tenantId, String aggregateType, String key) {
        if (jdbc == null || !hasText(key)) {
            return Optional.empty();
        }
        try {
            List<String> ids = jdbc.query(
                    """
                    SELECT run_id FROM legal_ai_execution_run
                     WHERE tenant_id=? AND aggregate_type=? AND idempotency_key=?
                    """,
                    (rs, row) -> rs.getString("run_id"),
                    tenantId,
                    aggregateType,
                    key);
            if (ids.isEmpty()) {
                return Optional.empty();
            }
            return findByRunId(ids.get(0));
        } catch (RuntimeException observationFailure) {
            warn("findByIdempotencyKey", key, observationFailure);
            return Optional.empty();
        }
    }

    @Override
    public Optional<ExecutionRunView> findByRunId(String runId) {
        if (jdbc == null || !hasText(runId)) {
            return Optional.empty();
        }
        try {
            List<ExecutionContext> contexts = jdbc.query(
                    """
                    SELECT run_id, trace_id, parent_run_id, tenant_id, owner_id, aggregate_type, aggregate_id,
                           stage_code, release_bundle_id, deadline_at, idempotency_key, status
                      FROM legal_ai_execution_run WHERE run_id=?
                    """,
                    (rs, row) -> new ExecutionContext(
                            new AggregateRef(
                                    rs.getString("aggregate_type"),
                                    rs.getString("aggregate_id"),
                                    rs.getString("tenant_id"),
                                    rs.getString("owner_id")),
                            rs.getString("run_id"),
                            rs.getString("trace_id"),
                            rs.getString("parent_run_id"),
                            rs.getString("stage_code"),
                            rs.getString("release_bundle_id"),
                            rs.getTimestamp("deadline_at") == null
                                    ? null
                                    : rs.getTimestamp("deadline_at").toInstant(),
                            rs.getString("idempotency_key")),
                    runId);
            if (contexts.isEmpty()) {
                return Optional.empty();
            }
            ExecutionContext context = contexts.get(0);
            RunStatus status = jdbc.queryForObject(
                    "SELECT status FROM legal_ai_execution_run WHERE run_id=?",
                    (rs, row) -> RunStatus.valueOf(rs.getString("status")),
                    runId);
            List<SpanHandle> spans = jdbc.query(
                    """
                    SELECT span_id, run_id, parent_span_id, sequence_no, stage_code, status
                      FROM legal_ai_execution_span WHERE run_id=? ORDER BY sequence_no
                    """,
                    (rs, row) -> new SpanHandle(
                            rs.getString("span_id"),
                            rs.getString("run_id"),
                            rs.getString("parent_span_id"),
                            rs.getInt("sequence_no"),
                            rs.getString("stage_code"),
                            SpanStatus.valueOf(rs.getString("status")),
                            context),
                    runId);
            return Optional.of(new ExecutionRunView(context, status, 1, spans));
        } catch (RuntimeException observationFailure) {
            warn("findByRunId", runId, observationFailure);
            return Optional.empty();
        }
    }

    @Override
    public List<ExecutionRunView> findByAggregate(String tenantId, String aggregateType, String aggregateId) {
        if (jdbc == null || !hasText(tenantId) || !hasText(aggregateType) || !hasText(aggregateId)) {
            return List.of();
        }
        try {
            List<String> ids = jdbc.query(
                    """
                    SELECT run_id FROM legal_ai_execution_run
                     WHERE tenant_id=? AND aggregate_type=? AND aggregate_id=?
                     ORDER BY create_dt DESC
                    """,
                    (rs, row) -> rs.getString("run_id"),
                    tenantId,
                    aggregateType,
                    aggregateId);
            List<ExecutionRunView> views = new java.util.ArrayList<>();
            for (String id : ids) {
                findByRunId(id).ifPresent(views::add);
            }
            return views;
        } catch (RuntimeException observationFailure) {
            warn("findByAggregate", aggregateId, observationFailure);
            return List.of();
        }
    }

    private void insertRun(ExecutionContext context, RunStatus status) {
        jdbc.update(
                """
                INSERT INTO legal_ai_execution_run
                  (run_id, trace_id, parent_run_id, tenant_id, owner_id, aggregate_type, aggregate_id,
                   stage_code, release_bundle_id, status, deadline_at, started_at, attempt_no,
                   idempotency_key, create_dt, update_dt)
                VALUES (?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?)
                """,
                context.runId(),
                context.traceId(),
                context.parentRunId(),
                context.aggregate().tenantId(),
                context.aggregate().ownerId(),
                context.aggregate().aggregateType(),
                context.aggregate().aggregateId(),
                context.stageCode(),
                context.releaseBundleId(),
                status.name(),
                timestamp(context.deadlineAt()),
                timestamp(Instant.now()),
                1,
                context.idempotencyKey(),
                timestamp(Instant.now()),
                timestamp(Instant.now()));
    }

    private void insertSpan(SpanHandle span, Instant startedAt) {
        if (jdbc == null || span == null || span.context() == null) {
            return;
        }
        try {
            jdbc.update(
                    """
                    INSERT INTO legal_ai_execution_span
                      (span_id, run_id, parent_span_id, tenant_id, aggregate_type, aggregate_id, stage_code,
                       sequence_no, status, error_code, started_at, finished_at, create_dt)
                    VALUES (?,?,?,?,?,?,?,?,?,?,?,?,?)
                    """,
                    span.spanId(),
                    span.runId(),
                    span.parentSpanId(),
                    span.context().aggregate().tenantId(),
                    span.context().aggregate().aggregateType(),
                    span.context().aggregate().aggregateId(),
                    span.stageCode(),
                    span.sequence(),
                    SpanStatus.STARTED.name(),
                    null,
                    timestamp(startedAt),
                    null,
                    timestamp(Instant.now()));
        } catch (RuntimeException observationFailure) {
            warn("insertSpan", span.runId(), observationFailure);
        }
    }

    private void updateSpan(SpanHandle span, SpanStatus status, String errorCode, Instant finishedAt) {
        if (jdbc == null || span == null) {
            return;
        }
        try {
            jdbc.update(
                    """
                    UPDATE legal_ai_execution_span
                       SET status=?, error_code=?, finished_at=?
                     WHERE span_id=?
                    """,
                    status.name(),
                    errorCode,
                    timestamp(finishedAt),
                    span.spanId());
        } catch (RuntimeException observationFailure) {
            warn("updateSpan", span.runId(), observationFailure);
        }
    }

    private ExecutionContext contextOf(StartRunCommand command) {
        String runId = hasText(command.runId()) ? command.runId() : newId();
        String traceId = hasText(command.traceId()) ? command.traceId() : newId();
        return new ExecutionContext(
                command.aggregate(),
                runId,
                traceId,
                command.parentRunId(),
                command.stageCode(),
                command.releaseBundleId(),
                command.deadlineAt(),
                command.idempotencyKey());
    }

    private static Timestamp timestamp(Instant instant) {
        return instant == null ? null : Timestamp.from(instant);
    }

    private static String truncate(String value) {
        if (value == null || value.length() <= 500) {
            return value;
        }
        return value.substring(0, 500);
    }

    private static boolean hasText(String value) {
        return value != null && !value.isBlank();
    }

    private static String newId() {
        return UUID.randomUUID().toString().replace("-", "");
    }

    private static void warn(String action, String runId, RuntimeException failure) {
        log.warn(
                "platform observation {} failed runId={} status={}: {}",
                action,
                runId,
                OBSERVATION_UNAVAILABLE,
                failure.getMessage());
    }
}
