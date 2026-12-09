package com.moonligh.caseanalysis.infrastructure.runtime.jdbc;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.moonligh.consult.framework.runtime.governance.CreateBundleCommand;
import com.moonligh.consult.framework.runtime.governance.ReleaseBundle;
import com.moonligh.consult.framework.runtime.governance.ReleaseStatus;
import com.moonligh.consult.framework.runtime.governance.VersionRef;
import java.util.Map;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.embedded.EmbeddedDatabase;
import org.springframework.jdbc.datasource.embedded.EmbeddedDatabaseBuilder;
import org.springframework.jdbc.datasource.embedded.EmbeddedDatabaseType;

class JdbcReleaseGovernanceTest {

    private EmbeddedDatabase db;
    private JdbcTemplate jdbc;

    @BeforeEach
    void setUp() {
        db = new EmbeddedDatabaseBuilder()
                .setType(EmbeddedDatabaseType.H2)
                .setName("aiplatform-gov" + System.nanoTime()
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
    void persistSurvivesReloadAndSqlOutageDoesNotThrowOnFreeze() {
        JdbcReleaseGovernance gov = new JdbcReleaseGovernance(jdbc);
        ReleaseBundle created = gov.create(new CreateBundleCommand(
                "tenant-a",
                "CASE_ANALYSIS",
                "v1",
                Map.of("prompt", new VersionRef("prompt", "p1", "phash")),
                "eval://r",
                "eval-hash"));
        gov.submitForReview(created.ref().bundleId());
        gov.approve(created.ref().bundleId(), "alice", "eval-hash", "ok");
        gov.approve(created.ref().bundleId(), "bob", "eval-hash", "ok");
        gov.publish(created.ref().bundleId());

        JdbcReleaseGovernance reloaded = new JdbcReleaseGovernance(jdbc);
        assertEquals(ReleaseStatus.PUBLISHED, reloaded.findById(created.ref().bundleId()).orElseThrow().status());
        assertEquals(
                created.ref().bundleId(),
                reloaded.freezeForRun("run-1", "tenant-a", "CASE_ANALYSIS").orElseThrow().bundleId());

        JdbcTemplate failing = new JdbcTemplate() {
            @Override
            public int update(String sql, Object... args) {
                throw new DataAccessResourceFailureException("down");
            }
        };
        JdbcReleaseGovernance down = new JdbcReleaseGovernance(failing);
        assertDoesNotThrow(() -> down.freezeForRun("run-x", "tenant-a", "CASE_ANALYSIS"));
        assertTrue(down.allowsNewRun("tenant-a", "CASE_ANALYSIS"));
    }

    @Test
    void ruleViolationsStillThrow() {
        JdbcReleaseGovernance gov = new JdbcReleaseGovernance(jdbc);
        ReleaseBundle created = gov.create(new CreateBundleCommand(
                "tenant-a",
                "CASE_ANALYSIS",
                "v1",
                Map.of(),
                "eval://r",
                "eval-hash"));
        gov.submitForReview(created.ref().bundleId());
        assertThrows(
                IllegalArgumentException.class,
                () -> gov.approve(created.ref().bundleId(), "alice", "wrong-hash", "no"));
    }
}
