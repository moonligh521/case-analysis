package com.moonligh.caseanalysis.analysis.execution;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.moonligh.caseanalysis.analysis.InMemoryCaseRunScheduler;
import com.moonligh.caseanalysis.infra.caseanalysis.CaseAnalysisSessionDocument;
import com.moonligh.consult.framework.runtime.contract.ExecutionContext;
import com.moonligh.consult.framework.runtime.contract.StageCodeRegistry;
import com.moonligh.consult.framework.runtime.execution.ArtifactReceipt;
import com.moonligh.consult.framework.runtime.execution.ExecutionRunView;
import com.moonligh.consult.framework.runtime.execution.ExecutionTracePort;
import com.moonligh.consult.framework.runtime.execution.InMemoryExecutionTracePort;
import com.moonligh.consult.framework.runtime.execution.RunOutcome;
import com.moonligh.consult.framework.runtime.execution.SpanHandle;
import com.moonligh.consult.framework.runtime.execution.SpanOutcome;
import com.moonligh.consult.framework.runtime.execution.StartRunCommand;
import com.moonligh.consult.framework.runtime.execution.StartSpanCommand;
import com.moonligh.consult.framework.runtime.governance.CreateBundleCommand;
import com.moonligh.consult.framework.runtime.governance.InMemoryReleaseGovernance;
import com.moonligh.consult.framework.runtime.governance.ReleaseApproval;
import com.moonligh.consult.framework.runtime.governance.ReleaseBundle;
import com.moonligh.consult.framework.runtime.governance.ReleaseBundleRef;
import com.moonligh.consult.framework.runtime.governance.ReleaseBundleRequiredException;
import com.moonligh.consult.framework.runtime.governance.ReleaseGovernancePort;
import com.moonligh.consult.framework.runtime.governance.ReleaseIncident;
import com.moonligh.consult.framework.runtime.governance.RolloutRule;
import com.moonligh.consult.framework.runtime.governance.VersionRef;
import com.moonligh.consult.framework.runtime.governance.CapabilityMetrics;
import com.moonligh.consult.framework.runtime.governance.CircuitBreakerThresholds;
import com.moonligh.caseanalysis.service.caseanalysis.DualWriteNodeRunFacade;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

class CaseAnalysisExecutionPlatformAdapterTest {

    @AfterEach
    void clearStages() {
        StageCodeRegistry.clearForTest();
    }

    @Test
    void mappingHashUsesAnalysisStageAndStatus() {
        assertEquals("ANALYSIS_P08|SUCCEEDED|1", CaseAnalysisExecutionPlatformAdapter.mappingHash("P08", "SUCCEEDED", 1));
    }

    @Test
    void platformWriteFailureQueuesOutboxWithoutChangingBusiness() {
        InMemoryCaseRunScheduler scheduler = new InMemoryCaseRunScheduler();
        CaseAnalysisExecutionPlatformAdapter adapter =
                new CaseAnalysisExecutionPlatformAdapter(new ThrowingExecutionTracePort(), Runnable::run, true);
        DualWriteNodeRunFacade facade = new DualWriteNodeRunFacade(scheduler, null, null, adapter);
        CaseAnalysisSessionDocument doc = new CaseAnalysisSessionDocument();
        doc.setSessionId("sess-1");
        doc.setResultVersion(1);
        String runId = facade.startResultTab(doc, "P08", "tab=judgment");
        facade.succeed(doc, runId, Map.of("tab", "judgment"));
        assertEquals("SUCCEEDED", doc.getNodeRuns().get(0).getStatus());
        assertTrue(adapter.pendingOutbox() > 0);
    }

    @Test
    void freezeFailureAndSuspendedBundleDoNotChangeBusinessSnapshot() {
        InMemoryCaseRunScheduler scheduler = new InMemoryCaseRunScheduler();
        CaseAnalysisExecutionPlatformAdapter adapter = new CaseAnalysisExecutionPlatformAdapter(
                new ThrowingExecutionTracePort(), Runnable::run, true, new ThrowingReleaseGovernance());
        DualWriteNodeRunFacade facade = new DualWriteNodeRunFacade(scheduler, null, null, adapter);
        CaseAnalysisSessionDocument doc = new CaseAnalysisSessionDocument();
        doc.setSessionId("sess-1");
        doc.setResultVersion(1);
        String runId = facade.startResultTab(doc, "P08", "tab=judgment");
        facade.succeed(doc, runId, Map.of("tab", "judgment"));
        assertEquals("SUCCEEDED", doc.getNodeRuns().get(0).getStatus());
    }

    @Test
    void inFlightRunKeepsFrozenBundleAfterSuspend() {
        InMemoryReleaseGovernance gov = new InMemoryReleaseGovernance();
        ReleaseBundle published = publish(gov);
        InMemoryExecutionTracePort port = new InMemoryExecutionTracePort();
        CaseAnalysisExecutionPlatformAdapter adapter =
                new CaseAnalysisExecutionPlatformAdapter(port, Runnable::run, true, gov);
        ExecutionTraceScope.Handle live =
                new ExecutionTraceScope.Handle("t1", "run-live", null, "tenant-a", "o1", "s1", "a1", "act", new AtomicInteger(), "P08");
        adapter.attachRun(live);
        assertEquals(published.ref().bundleId(), port.findByRunId("run-live").orElseThrow().context().releaseBundleId());

        gov.suspend(published.ref().bundleId(), "incident");
        adapter.attachRun(live);
        assertEquals(published.ref().bundleId(), port.findByRunId("run-live").orElseThrow().context().releaseBundleId());

        ExecutionTraceScope.Handle next =
                new ExecutionTraceScope.Handle("t2", "run-new", null, "tenant-a", "o1", "s1", "a1", "act", new AtomicInteger(), "P08");
        adapter.attachRun(next);
        assertNull(port.findByRunId("run-new").orElseThrow().context().releaseBundleId());
    }

    @Test
    void requireBundleForRunRejectsWhenNoPublishedBundle() {
        InMemoryExecutionTracePort port = new InMemoryExecutionTracePort();
        CaseAnalysisExecutionPlatformAdapter adapter = new CaseAnalysisExecutionPlatformAdapter(
                port, Runnable::run, true, new InMemoryReleaseGovernance(), true);
        ExecutionTraceScope.Handle handle =
                new ExecutionTraceScope.Handle("t1", "run-x", null, "tenant-a", "o1", "s1", "a1", "act", new AtomicInteger(), "P08");
        org.junit.jupiter.api.Assertions.assertThrows(
                ReleaseBundleRequiredException.class, () -> adapter.freezeBundleId(handle));
    }

    private static ReleaseBundle publish(InMemoryReleaseGovernance gov) {
        ReleaseBundle created = gov.create(new CreateBundleCommand(
                "tenant-a",
                "CASE_ANALYSIS",
                "v1",
                Map.of("prompt", new VersionRef("prompt", "p1", "ph")),
                "eval://r",
                "eval-hash"));
        gov.submitForReview(created.ref().bundleId());
        gov.approve(created.ref().bundleId(), "alice", "eval-hash", "ok");
        gov.approve(created.ref().bundleId(), "bob", "eval-hash", "ok");
        return gov.publish(created.ref().bundleId());
    }

    private static final class ThrowingReleaseGovernance implements ReleaseGovernancePort {
        @Override
        public ReleaseBundle create(CreateBundleCommand command) {
            throw new IllegalStateException("governance down");
        }

        @Override
        public ReleaseBundle submitForReview(String bundleId) {
            throw new IllegalStateException("governance down");
        }

        @Override
        public ReleaseApproval approve(String bundleId, String reviewer, String reportHash, String reason) {
            throw new IllegalStateException("governance down");
        }

        @Override
        public ReleaseBundle reject(String bundleId, String reviewer, String reason) {
            throw new IllegalStateException("governance down");
        }

        @Override
        public ReleaseBundle startCanary(String bundleId, RolloutRule rule) {
            throw new IllegalStateException("governance down");
        }

        @Override
        public ReleaseBundle publish(String bundleId) {
            throw new IllegalStateException("governance down");
        }

        @Override
        public ReleaseBundle suspend(String bundleId, String reason) {
            throw new IllegalStateException("governance down");
        }

        @Override
        public ReleaseBundle rollback(String bundleId) {
            throw new IllegalStateException("governance down");
        }

        @Override
        public ReleaseBundle retire(String bundleId) {
            throw new IllegalStateException("governance down");
        }

        @Override
        public Optional<ReleaseBundle> findById(String bundleId) {
            throw new IllegalStateException("governance down");
        }

        @Override
        public Optional<ReleaseBundleRef> freezeForRun(String runId, String tenantId, String capabilityCode) {
            throw new IllegalStateException("governance down");
        }

        @Override
        public boolean allowsNewRun(String tenantId, String capabilityCode) {
            throw new IllegalStateException("governance down");
        }

        @Override
        public Optional<ReleaseIncident> trip(CapabilityMetrics metrics, CircuitBreakerThresholds thresholds) {
            throw new IllegalStateException("governance down");
        }

        @Override
        public List<ReleaseApproval> approvals(String bundleId) {
            throw new IllegalStateException("governance down");
        }
    }

    private static final class ThrowingExecutionTracePort implements ExecutionTracePort {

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
