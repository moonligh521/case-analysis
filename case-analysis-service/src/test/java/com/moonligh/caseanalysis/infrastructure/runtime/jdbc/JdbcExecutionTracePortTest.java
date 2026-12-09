package com.moonligh.caseanalysis.infrastructure.runtime.jdbc;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.moonligh.consult.framework.runtime.contract.AggregateRef;
import com.moonligh.consult.framework.runtime.contract.AggregateTypes;
import com.moonligh.consult.framework.runtime.contract.ArtifactClassification;
import com.moonligh.consult.framework.runtime.contract.ExecutionContext;
import com.moonligh.consult.framework.runtime.contract.RunStatus;
import com.moonligh.consult.framework.runtime.contract.SpanStatus;
import com.moonligh.consult.framework.runtime.contract.StageCodeRegistry;
import com.moonligh.consult.framework.runtime.execution.ArtifactReceipt;
import com.moonligh.consult.framework.runtime.execution.RunOutcome;
import com.moonligh.consult.framework.runtime.execution.SpanHandle;
import com.moonligh.consult.framework.runtime.execution.SpanOutcome;
import com.moonligh.consult.framework.runtime.execution.StartRunCommand;
import com.moonligh.consult.framework.runtime.execution.StartSpanCommand;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.embedded.EmbeddedDatabase;
import org.springframework.jdbc.datasource.embedded.EmbeddedDatabaseBuilder;
import org.springframework.jdbc.datasource.embedded.EmbeddedDatabaseType;

class JdbcExecutionTracePortTest {

    private static final String STAGE = "ANALYSIS_P05";

    private EmbeddedDatabase db;
    private JdbcExecutionTracePort port;

    @BeforeEach
    void setUp() {
        StageCodeRegistry.clearForTest();
        StageCodeRegistry.register(STAGE);
        db = new EmbeddedDatabaseBuilder()
                .setType(EmbeddedDatabaseType.H2)
                .setName("aiplatform" + System.nanoTime()
                        + ";MODE=MySQL;DATABASE_TO_LOWER=TRUE;DEFAULT_NULL_ORDERING=HIGH")
                .addScript("classpath:schema-ai-platform-h2.sql")
                .build();
        port = new JdbcExecutionTracePort(new JdbcTemplate(db));
    }

    @AfterEach
    void tearDown() {
        StageCodeRegistry.clearForTest();
        if (db != null) {
            db.shutdown();
        }
    }

    @Test
    void sameTenantTypeAndKeyReuseOneRun() {
        ExecutionContext first = port.startRun(command("tenant-a", "key-1", null));
        ExecutionContext second = port.startRun(command("tenant-a", "key-1", null));
        assertEquals(first.runId(), second.runId());
        assertEquals(RunStatus.RUNNING, port.findByRunId(first.runId()).orElseThrow().status());
    }

    @Test
    void otherTenantMayReuseTheSameIdempotencyKey() {
        ExecutionContext one = port.startRun(command("tenant-a", "shared", "run-a"));
        ExecutionContext two = port.startRun(command("tenant-b", "shared", "run-b"));
        assertNotEquals(one.runId(), two.runId());
    }

    @Test
    void persistSpanArtifactAndFinishWithoutThrowing() {
        ExecutionContext ctx = port.startRun(command("tenant-a", "span-1", "run-1"));
        SpanHandle span = port.startSpan(ctx, new StartSpanCommand(STAGE, null));
        port.finishSpan(span, SpanOutcome.succeeded());
        port.recordArtifact(
                ctx,
                new ArtifactReceipt(
                        "art-1",
                        "FACT_SET",
                        "obj://facts",
                        "hash-1",
                        "v1",
                        ctx.runId(),
                        ArtifactClassification.INTERNAL));
        port.finishRun(ctx, RunOutcome.succeeded());
        var view = port.findByRunId(ctx.runId()).orElseThrow();
        assertEquals(RunStatus.SUCCEEDED, view.status());
        assertEquals(1, view.spans().size());
        assertEquals(SpanStatus.SUCCEEDED, view.spans().get(0).status());
    }

    @Test
    void infrastructureFailureDoesNotThrowToCaller() {
        JdbcTemplate failing = new JdbcTemplate() {
            @Override
            public int update(String sql, Object... args) {
                throw new DataAccessResourceFailureException("down");
            }
        };
        JdbcExecutionTracePort down = new JdbcExecutionTracePort(failing);
        ExecutionContext ctx = assertDoesNotThrow(() -> down.startRun(command("tenant-a", "down-1", "run-down")));
        assertDoesNotThrow(() -> down.startSpan(ctx, new StartSpanCommand(STAGE, null)));
        assertDoesNotThrow(() -> down.finishRun(ctx, RunOutcome.succeeded()));
        assertTrue(down.findByRunId(ctx.runId()).isEmpty());
    }

    private static StartRunCommand command(String tenantId, String idempotencyKey, String runId) {
        return new StartRunCommand(
                new AggregateRef(AggregateTypes.CASE_ANALYSIS, "session-1", tenantId, "owner-1"),
                STAGE,
                "bundle-1",
                null,
                idempotencyKey,
                null,
                "trace-" + tenantId,
                runId);
    }
}
