package com.moonligh.caseanalysis.infrastructure.runtime.jdbc;

import com.moonligh.consult.framework.runtime.contract.AggregateRef;
import com.moonligh.consult.framework.runtime.evaluation.EvaluationPort;
import com.moonligh.consult.framework.runtime.evaluation.EvaluationRun;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;

public final class JdbcEvaluationPort implements EvaluationPort {

    private static final Logger log = LoggerFactory.getLogger(JdbcEvaluationPort.class);

    private static final RowMapper<EvaluationRun> ROW = (rs, row) -> new EvaluationRun(
            rs.getString("evaluation_id"),
            rs.getString("run_id"),
            new AggregateRef(
                    rs.getString("aggregate_type"),
                    rs.getString("aggregate_id"),
                    rs.getString("tenant_id"),
                    null),
            rs.getString("capability_code"),
            rs.getString("stage_code"),
            rs.getString("document_type_code"),
            rs.getString("release_bundle_id"),
            rs.getString("suite_code"),
            rs.getString("case_id"),
            rs.getString("scorecard_code"),
            rs.getString("score_json"),
            rs.getString("status"));

    private final JdbcTemplate jdbc;

    public JdbcEvaluationPort(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public void record(EvaluationRun run) {
        if (jdbc == null || run == null || run.aggregate() == null) {
            return;
        }
        try {
            jdbc.update(
                    """
                    INSERT INTO legal_ai_evaluation_run
                      (evaluation_id, run_id, tenant_id, aggregate_type, aggregate_id, capability_code,
                       stage_code, document_type_code, release_bundle_id, suite_code, case_id,
                       scorecard_code, score_json, status, create_dt)
                    VALUES (?,?,?,?,?,?,?,?,?,?,?,?,?,?,?)
                    """,
                    hasText(run.evaluationId()) ? run.evaluationId() : newId(),
                    run.runId(),
                    run.aggregate().tenantId(),
                    run.aggregate().aggregateType(),
                    run.aggregate().aggregateId(),
                    run.capabilityCode(),
                    run.stageCode(),
                    run.documentTypeCode(),
                    run.releaseBundleId(),
                    run.suiteCode() == null ? "default" : run.suiteCode(),
                    run.caseId(),
                    run.scorecardCode(),
                    run.scoreJson(),
                    run.status() == null ? "PENDING" : run.status(),
                    Timestamp.from(Instant.now()));
        } catch (RuntimeException observationFailure) {
            log.warn("platform evaluation write failed: {}", observationFailure.getMessage());
        }
    }

    @Override
    public Optional<EvaluationRun> findById(String evaluationId) {
        if (jdbc == null || !hasText(evaluationId)) {
            return Optional.empty();
        }
        try {
            List<EvaluationRun> rows = jdbc.query(
                    "SELECT * FROM legal_ai_evaluation_run WHERE evaluation_id=?", ROW, evaluationId);
            return rows.isEmpty() ? Optional.empty() : Optional.of(rows.get(0));
        } catch (RuntimeException observationFailure) {
            log.warn("platform evaluation find failed: {}", observationFailure.getMessage());
            return Optional.empty();
        }
    }

    @Override
    public List<EvaluationRun> findByAggregate(String tenantId, String aggregateType, String aggregateId) {
        if (jdbc == null) {
            return List.of();
        }
        try {
            return jdbc.query(
                    """
                    SELECT * FROM legal_ai_evaluation_run
                     WHERE tenant_id=? AND aggregate_type=? AND aggregate_id=?
                    """,
                    ROW,
                    tenantId,
                    aggregateType,
                    aggregateId);
        } catch (RuntimeException observationFailure) {
            log.warn("platform evaluation list failed: {}", observationFailure.getMessage());
            return List.of();
        }
    }

    private static boolean hasText(String value) {
        return value != null && !value.isBlank();
    }

    private static String newId() {
        return UUID.randomUUID().toString().replace("-", "");
    }
}
