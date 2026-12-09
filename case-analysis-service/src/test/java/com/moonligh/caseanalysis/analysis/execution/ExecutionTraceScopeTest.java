package com.moonligh.caseanalysis.analysis.execution;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.moonligh.caseanalysis.infra.caseanalysis.execution.JdbcExecutionFactRepository;
import com.moonligh.consult.framework.runtime.contract.ExecutionContext;
import com.moonligh.consult.framework.runtime.contract.StageCodeRegistry;
import com.moonligh.consult.framework.runtime.execution.ArtifactReceipt;
import com.moonligh.consult.framework.runtime.execution.ExecutionRunView;
import com.moonligh.consult.framework.runtime.execution.ExecutionTracePort;
import com.moonligh.consult.framework.runtime.execution.RunOutcome;
import com.moonligh.consult.framework.runtime.execution.SpanHandle;
import com.moonligh.consult.framework.runtime.execution.SpanOutcome;
import com.moonligh.consult.framework.runtime.execution.StartRunCommand;
import com.moonligh.consult.framework.runtime.execution.StartSpanCommand;
import java.time.Instant;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

class ExecutionTraceScopeTest {

    @AfterEach
    void clear() {
        new ExecutionTraceScope(new ExecutionObservabilityProperties(), null).close();
        StageCodeRegistry.clearForTest();
    }

    @Test
    void openTraceIsVisibleToWrappedAsync() throws Exception {
        ExecutionTraceScope scope = new ExecutionTraceScope(new ExecutionObservabilityProperties(), null);
        var handle = scope.openTrace("sess-1", "act-1", "STEP3_NEXT");
        assertNotNull(handle.traceId());
        String[] seen = new String[1];
        Runnable wrapped = scope.wrap(() -> {
            seen[0] = scope.current().traceId();
        });
        scope.close();
        wrapped.run();
        assertEquals(handle.traceId(), seen[0]);
    }

    @Test
    void attachExistingRunKeepsNodeCode() {
        ExecutionTraceScope scope = new ExecutionTraceScope(new ExecutionObservabilityProperties(), null);
        scope.openTrace("sess-1", "act-1", "STEP3_NEXT");
        scope.attachExistingRun("run-1", "P08");
        assertEquals("P08", scope.current().nodeCode());
        scope.close();
    }

    @Test
    void spanObservationFailureDoesNotOverrideSuccessfulBusinessResult() {
        ExecutionTraceScope scope = new ExecutionTraceScope(
                new ExecutionObservabilityProperties(), new ThrowingSpanRepository());
        scope.openTrace("sess-1", "act-1", "STEP3_NEXT");
        scope.attachExistingRun("run-1", "P08");

        assertEquals("business-result", scope.inSpan(ExecutionSpanCatalog.EXECUTE, () -> "business-result"));
        assertEquals("run-1", scope.current().runId());
        scope.close();
    }

    @Test
    void platformAdapterFailureDoesNotOverrideSuccessfulBusinessResult() {
        ExecutionTraceScope scope = new ExecutionTraceScope(
                new ExecutionObservabilityProperties(), new ThrowingSpanRepository());
        scope.setPlatformAdapter(
                new CaseAnalysisExecutionPlatformAdapter(new ThrowingPlatformPort(), Runnable::run, true));
        scope.openTrace("sess-1", "act-1", "STEP3_NEXT");
        scope.attachExistingRun("run-1", "P08");

        assertEquals("business-result", scope.inSpan(ExecutionSpanCatalog.EXECUTE, () -> "business-result"));
        assertEquals("run-1", scope.current().runId());
        scope.close();
    }

    private static final class ThrowingSpanRepository extends JdbcExecutionFactRepository {

        private ThrowingSpanRepository() {
            super(null, new ObjectMapper(), new ExecutionObservabilityProperties());
        }

        @Override
        public boolean available() {
            return true;
        }

        @Override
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
            throw new IllegalStateException("simulated observation outage");
        }
    }

    private static final class ThrowingPlatformPort implements ExecutionTracePort {

        @Override
        public ExecutionContext startRun(StartRunCommand command) {
            throw new IllegalStateException("simulated platform observation outage");
        }

        @Override
        public SpanHandle startSpan(ExecutionContext context, StartSpanCommand command) {
            throw new IllegalStateException("simulated platform observation outage");
        }

        @Override
        public void finishSpan(SpanHandle span, SpanOutcome outcome) {
            throw new IllegalStateException("simulated platform observation outage");
        }

        @Override
        public void finishRun(ExecutionContext context, RunOutcome outcome) {
            throw new IllegalStateException("simulated platform observation outage");
        }

        @Override
        public void recordArtifact(ExecutionContext context, ArtifactReceipt artifact) {
            throw new IllegalStateException("simulated platform observation outage");
        }

        @Override
        public Optional<ExecutionRunView> findByIdempotencyKey(String tenantId, String aggregateType, String key) {
            throw new IllegalStateException("simulated platform observation outage");
        }

        @Override
        public Optional<ExecutionRunView> findByRunId(String runId) {
            throw new IllegalStateException("simulated platform observation outage");
        }
    }
}
