package com.moonligh.caseanalysis.infrastructure.runtime.jdbc;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.moonligh.consult.framework.runtime.contract.AggregateRef;
import com.moonligh.consult.framework.runtime.contract.AggregateTypes;
import com.moonligh.consult.framework.runtime.evaluation.EvaluationRun;
import com.moonligh.consult.framework.runtime.evaluation.EvaluationStageCodes;
import com.moonligh.consult.framework.runtime.evaluation.ReviewDecisionCommand;
import com.moonligh.consult.framework.runtime.evaluation.ReviewDecisionType;
import com.moonligh.consult.framework.runtime.evaluation.ReviewTaskCommand;
import com.moonligh.consult.framework.runtime.quality.FindingSeverity;
import com.moonligh.consult.framework.runtime.quality.QualityFinding;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.embedded.EmbeddedDatabase;
import org.springframework.jdbc.datasource.embedded.EmbeddedDatabaseBuilder;
import org.springframework.jdbc.datasource.embedded.EmbeddedDatabaseType;

class JdbcQualityEvaluationPortTest {

    private EmbeddedDatabase db;
    private JdbcTemplate jdbc;

    @BeforeEach
    void setUp() {
        db = new EmbeddedDatabaseBuilder()
                .setType(EmbeddedDatabaseType.H2)
                .setName("aiplatform-eval" + System.nanoTime()
                        + ";MODE=MySQL;DATABASE_TO_LOWER=TRUE;DEFAULT_NULL_ORDERING=HIGH")
                .addScript("classpath:schema-ai-platform-h2.sql")
                .build();
        jdbc = new JdbcTemplate(db);
    }

    @AfterEach
    void tearDown() {
        if (db != null) {
            db.shutdown();
        }
    }

    @Test
    void qualityAndEvaluationPersistAndSurviveJdbcOutage() {
        AggregateRef aggregate = new AggregateRef(AggregateTypes.CASE_ANALYSIS, "sess-1", "tenant-a", "owner-1");
        JdbcQualityFindingPort findings = new JdbcQualityFindingPort(jdbc);
        findings.record(
                "run-1",
                aggregate,
                List.of(new QualityFinding("f1", "GUARD_BLOCK", FindingSeverity.BLOCK, "ev", "P11", Map.of(), "v1")));
        assertEquals(1, findings.findByRunId("run-1").size());

        JdbcEvaluationPort evals = new JdbcEvaluationPort(jdbc);
        evals.record(new EvaluationRun(
                "eval-1",
                "run-1",
                aggregate,
                "CASE_ANALYSIS",
                EvaluationStageCodes.ANALYSIS_SYNC,
                null,
                null,
                "case-gold",
                "s1",
                "lawyer-6d",
                "{\"aiTotal\":80}",
                "SCORED"));
        assertEquals("SCORED", evals.findById("eval-1").orElseThrow().status());
        assertEquals(EvaluationStageCodes.ANALYSIS_SYNC, evals.findById("eval-1").orElseThrow().stageCode());

        JdbcHumanReviewPort reviews = new JdbcHumanReviewPort(jdbc);
        var task = reviews.create(new ReviewTaskCommand(
                aggregate, "run-1", ReviewDecisionType.QUALITY_SAMPLE, "obj://r", "h1", "lawyer"));
        var decision = reviews.decide(new ReviewDecisionCommand(
                task.taskId(), ReviewDecisionType.QUALITY_SAMPLE, "APPROVED", "lawyer", "ok"));
        assertEquals(ReviewDecisionType.QUALITY_SAMPLE, decision.decisionType());

        JdbcTemplate failing = new JdbcTemplate() {
            @Override
            public int update(String sql, Object... args) {
                throw new DataAccessResourceFailureException("down");
            }
        };
        assertDoesNotThrow(() -> new JdbcQualityFindingPort(failing)
                .record("run-x", aggregate, List.of(new QualityFinding("f2", "X", FindingSeverity.WARN, null, null, Map.of(), "v1"))));
        assertTrue(new JdbcEvaluationPort(failing).findById("missing").isEmpty());
    }
}
