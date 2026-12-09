package com.moonligh.caseanalysis.infrastructure.runtime.jdbc;

import com.moonligh.consult.framework.runtime.contract.AggregateRef;
import com.moonligh.consult.framework.runtime.evaluation.HumanReviewPort;
import com.moonligh.consult.framework.runtime.evaluation.HumanReviewTask;
import com.moonligh.consult.framework.runtime.evaluation.ReviewDecision;
import com.moonligh.consult.framework.runtime.evaluation.ReviewDecisionCommand;
import com.moonligh.consult.framework.runtime.evaluation.ReviewDecisionType;
import com.moonligh.consult.framework.runtime.evaluation.ReviewTaskCommand;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.jdbc.core.JdbcTemplate;

public final class JdbcHumanReviewPort implements HumanReviewPort {

    private static final Logger log = LoggerFactory.getLogger(JdbcHumanReviewPort.class);

    private final JdbcTemplate jdbc;

    public JdbcHumanReviewPort(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public HumanReviewTask create(ReviewTaskCommand command) {
        if (command == null || command.decisionType() == null || command.aggregate() == null) {
            return null;
        }
        String taskId = newId();
        HumanReviewTask task = new HumanReviewTask(
                taskId,
                command.aggregate(),
                command.runId(),
                command.decisionType(),
                command.objectRef(),
                command.objectHash(),
                "OPEN",
                command.assignee());
        if (jdbc == null) {
            return task;
        }
        try {
            AggregateRef aggregate = command.aggregate();
            jdbc.update(
                    """
                    INSERT INTO legal_ai_review_task
                      (task_id, tenant_id, aggregate_type, aggregate_id, run_id, decision_type,
                       object_ref, object_hash, status, assignee, create_dt)
                    VALUES (?,?,?,?,?,?,?,?,?,?,?)
                    """,
                    taskId,
                    aggregate.tenantId(),
                    aggregate.aggregateType(),
                    aggregate.aggregateId(),
                    command.runId(),
                    command.decisionType().name(),
                    command.objectRef(),
                    command.objectHash(),
                    "OPEN",
                    command.assignee(),
                    Timestamp.from(Instant.now()));
        } catch (RuntimeException observationFailure) {
            log.warn("platform review task write failed: {}", observationFailure.getMessage());
        }
        return task;
    }

    @Override
    public ReviewDecision decide(ReviewDecisionCommand command) {
        if (command == null || command.decisionType() == null) {
            return null;
        }
        String decisionId = newId();
        ReviewDecision decision = new ReviewDecision(
                decisionId,
                command.taskId(),
                command.decisionType(),
                command.decision(),
                command.reviewer(),
                command.reason(),
                null);
        if (jdbc == null) {
            return decision;
        }
        try {
            List<AggregateRef> aggregates = jdbc.query(
                    "SELECT tenant_id, aggregate_type, aggregate_id, run_id, object_hash FROM legal_ai_review_task WHERE task_id=?",
                    (rs, row) -> new AggregateRef(
                            rs.getString("aggregate_type"),
                            rs.getString("aggregate_id"),
                            rs.getString("tenant_id"),
                            null),
                    command.taskId());
            AggregateRef aggregate = aggregates.isEmpty()
                    ? new AggregateRef("CASE_ANALYSIS", command.taskId(), "demo-tenant", null)
                    : aggregates.get(0);
            jdbc.update(
                    """
                    INSERT INTO legal_ai_review_decision
                      (decision_id, task_id, tenant_id, aggregate_type, aggregate_id, run_id,
                       decision_type, decision, reviewer, reason, object_hash, create_dt)
                    VALUES (?,?,?,?,?,?,?,?,?,?,?,?)
                    """,
                    decisionId,
                    command.taskId(),
                    aggregate.tenantId(),
                    aggregate.aggregateType(),
                    aggregate.aggregateId(),
                    null,
                    command.decisionType().name(),
                    command.decision(),
                    command.reviewer(),
                    command.reason(),
                    null,
                    Timestamp.from(Instant.now()));
            jdbc.update("UPDATE legal_ai_review_task SET status=? WHERE task_id=?", "DECIDED", command.taskId());
        } catch (RuntimeException observationFailure) {
            log.warn("platform review decision write failed: {}", observationFailure.getMessage());
        }
        return decision;
    }

    private static String newId() {
        return UUID.randomUUID().toString().replace("-", "");
    }
}
