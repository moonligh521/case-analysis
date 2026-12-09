package com.moonligh.caseanalysis.analysis.execution;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.moonligh.caseanalysis.analysis.CaseNodeRun;
import com.moonligh.caseanalysis.analysis.NodeRunCommand;
import com.moonligh.caseanalysis.analysis.RunOutcome;
import com.moonligh.caseanalysis.infra.caseanalysis.execution.JdbcExecutionFactRepository;
import com.moonligh.caseanalysis.infra.caseanalysis.execution.PersistentCaseRunScheduler;
import java.time.Duration;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.embedded.EmbeddedDatabase;
import org.springframework.jdbc.datasource.embedded.EmbeddedDatabaseBuilder;
import org.springframework.jdbc.datasource.embedded.EmbeddedDatabaseType;

class PersistentCaseRunSchedulerTest {

    @Test
    void enqueueClaimCompleteAndRecoverStayOnSameRunId() {
        EmbeddedDatabase db = new EmbeddedDatabaseBuilder()
                .setType(EmbeddedDatabaseType.H2)
                .setName("execrun;MODE=MySQL;DATABASE_TO_LOWER=TRUE;DEFAULT_NULL_ORDERING=HIGH")
                .addScript("classpath:execution/h2-execution-schema.sql")
                .build();
        try {
            JdbcTemplate jdbc = new JdbcTemplate(db);
            ExecutionObservabilityProperties props = new ExecutionObservabilityProperties();
            JdbcExecutionFactRepository repo = new JdbcExecutionFactRepository(jdbc, new ObjectMapper(), props);
            PersistentCaseRunScheduler scheduler = new PersistentCaseRunScheduler(repo);
            String runId = scheduler.enqueue(new NodeRunCommand(
                    "sess-1", "P08", "TAB", "tab=opinion", "fact-v1", null,
                    "trace-1", "act-1", "demo-tenant", "demo-user"));
            assertEquals(runId, scheduler.enqueue(new NodeRunCommand(
                    "sess-1", "P08", "TAB", "tab=opinion", "fact-v1", null,
                    "trace-1", "act-1", "demo-tenant", "demo-user")));
            assertTrue(scheduler.claim(runId, Duration.ofMinutes(20)));
            scheduler.complete(runId, RunOutcome.succeeded("out", Map.of("tab", "opinion")));
            CaseNodeRun done = scheduler.findByRunId(runId).orElseThrow();
            assertEquals("SUCCEEDED", done.status());
            assertEquals("sess-1", done.sessionId());
            String retry = scheduler.enqueue(new NodeRunCommand(
                    "sess-1", "P08", "TAB", "tab=opinion", "fact-v1", null,
                    "trace-1", "act-2", "demo-tenant", "demo-user"));
            assertNotEquals(runId, retry);
            String other = scheduler.enqueue(new NodeRunCommand(
                    "sess-1", "P07", "TAB", "tab=lawApply", "fact-v1", runId,
                    "trace-1", "act-1", "demo-tenant", "demo-user"));
            assertNotEquals(runId, other);
        } finally {
            db.shutdown();
        }
    }
}
