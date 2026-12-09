package com.moonligh.caseanalysis.service.caseanalysis;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.Instant;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;

class JdbcCaseAnalysisWriteActionStoreTest {
    private JdbcTemplate jdbc;

    @BeforeEach
    void setUp() {
        var ds = new DriverManagerDataSource(
                "jdbc:h2:mem:write_action;MODE=MySQL;DB_CLOSE_DELAY=-1", "sa", "");
        jdbc = new JdbcTemplate(ds);
        jdbc.execute("DROP TABLE IF EXISTS legal_case_analysis_action");
        jdbc.execute("""
                CREATE TABLE legal_case_analysis_action (
                  session_id VARCHAR(64) NOT NULL, action_id VARCHAR(128) NOT NULL,
                  revision BIGINT NOT NULL, action VARCHAR(32) NOT NULL,
                  action_type VARCHAR(64), revision_layer VARCHAR(16),
                  payload_fingerprint VARCHAR(64) NOT NULL, status VARCHAR(32) NOT NULL,
                  response_json CLOB NOT NULL, error_code VARCHAR(64), error_message VARCHAR(1000),
                  create_dt TIMESTAMP NOT NULL, update_dt TIMESTAMP NOT NULL,
                  expire_dt TIMESTAMP NOT NULL, PRIMARY KEY(session_id, action_id))
                """);
    }

    @Test
    void crossReplicaClaimIsAtomicAndRestartReadsStableResponse() {
        JdbcCaseAnalysisWriteActionStore replicaA = new JdbcCaseAnalysisWriteActionStore(jdbc);
        JdbcCaseAnalysisWriteActionStore replicaB = new JdbcCaseAnalysisWriteActionStore(jdbc);
        Instant now = Instant.now();
        var record = new CaseAnalysisWriteActionRecord(
                "sid", "action", "OCR_CONFIRM", CaseAnalysisRevisionLayer.INPUT, 7L,
                "fingerprint", "RUNNING", null, null, null, now, now, now.plusSeconds(3600));

        assertTrue(replicaA.claim(record));
        assertFalse(replicaB.claim(record));
        assertTrue(replicaA.transition(
                "sid", "action", "RUNNING", "SUCCEEDED", "{\"ok\":true}",
                null, null, Instant.now()));

        JdbcCaseAnalysisWriteActionStore restarted = new JdbcCaseAnalysisWriteActionStore(jdbc);
        var replay = restarted.find("sid", "action").orElseThrow();
        assertEquals("SUCCEEDED", replay.status());
        assertEquals("{\"ok\":true}", replay.responseJson());
        assertEquals(CaseAnalysisRevisionLayer.INPUT, replay.revisionLayer());
    }
}
