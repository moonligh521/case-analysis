package com.moonligh.caseanalysis.service.caseanalysis;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.moonligh.caseanalysis.domain.caseanalysis.enums.CaseAnalysisNextStepAction;
import com.moonligh.caseanalysis.domain.caseanalysis.model.CaseAnalysisActionRecord;
import com.moonligh.caseanalysis.domain.caseanalysis.res.NextStepRes;
import com.moonligh.caseanalysis.infra.jdbc.JdbcJsonCodec;
import java.time.Instant;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;

class JdbcCaseAnalysisActionIdempotencyStoreTest {
    private JdbcTemplate jdbc;

    @BeforeEach
    void setUp() {
        var dataSource = new DriverManagerDataSource(
                "jdbc:h2:mem:idempotency;MODE=MySQL;DB_CLOSE_DELAY=-1", "sa", "");
        jdbc = new JdbcTemplate(dataSource);
        jdbc.execute("DROP TABLE IF EXISTS legal_case_analysis_action");
        jdbc.execute("""
                CREATE TABLE legal_case_analysis_action (
                  session_id VARCHAR(64) NOT NULL,
                  action_id VARCHAR(128) NOT NULL,
                  revision BIGINT NOT NULL,
                  action VARCHAR(32) NOT NULL,
                  payload_fingerprint VARCHAR(64) NOT NULL,
                  status VARCHAR(16) NOT NULL,
                  response_json CLOB NOT NULL,
                  error_code VARCHAR(64),
                  error_message VARCHAR(1000),
                  create_dt TIMESTAMP NOT NULL,
                  update_dt TIMESTAMP NOT NULL,
                  expire_dt TIMESTAMP NOT NULL,
                  PRIMARY KEY(session_id, action_id))
                """);
    }

    @Test
    void twoInstancesAtomicallyClaimSameSessionActionOnlyOnce() {
        var first = store();
        var second = store();

        assertTrue(first.claim(record("action-1", "run-1")));
        assertFalse(second.claim(record("action-1", "run-2")));
        assertEquals(
                "run-1",
                second.find("sid", "action-1").orElseThrow().response().getRunId());
    }

    @Test
    void completedResponseSurvivesStoreRestart() {
        var first = store();
        CaseAnalysisActionRecord running = record("action-1", "run-1");
        first.claim(running);
        NextStepRes completed = running.response();
        completed.setStatus("SUCCEEDED");
        first.update(running.complete("SUCCEEDED", completed, null, null, Instant.now()));

        var restarted = store();

        assertEquals("SUCCEEDED", restarted.find("sid", "action-1").orElseThrow().status());
        assertEquals("run-1", restarted.find("sid", "action-1").orElseThrow().response().getRunId());
    }

    private JdbcCaseAnalysisActionIdempotencyStore store() {
        ObjectMapper mapper = new ObjectMapper().findAndRegisterModules();
        return new JdbcCaseAnalysisActionIdempotencyStore(jdbc, new JdbcJsonCodec(mapper));
    }

    private static CaseAnalysisActionRecord record(String actionId, String runId) {
        NextStepRes response = new NextStepRes();
        response.setSessionId("sid");
        response.setRevision(3L);
        response.setActionId(actionId);
        response.setAction(CaseAnalysisNextStepAction.STEP1_NEXT);
        response.setRunId(runId);
        response.setStatus("RUNNING");
        response.setPromptNodes(java.util.List.of("P03"));
        return CaseAnalysisActionRecord.running(
                "sid", 3L, actionId, CaseAnalysisNextStepAction.STEP1_NEXT,
                response, Instant.now());
    }
}
