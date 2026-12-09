package com.moonligh.caseanalysis.infrastructure.runtime;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.moonligh.consult.framework.runtime.contract.AggregateRef;
import com.moonligh.consult.framework.runtime.contract.AggregateTypes;
import com.moonligh.consult.framework.runtime.contract.StageCodeRegistry;
import com.moonligh.consult.framework.runtime.evaluation.InMemoryEvaluationPort;
import com.moonligh.consult.framework.runtime.execution.InMemoryExecutionTracePort;
import com.moonligh.consult.framework.runtime.execution.StartRunCommand;
import com.moonligh.consult.framework.runtime.governance.InMemoryReleaseGovernance;
import com.moonligh.consult.framework.runtime.quality.InMemoryQualityFindingPort;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class LegalAiExecutionQueryServiceTest {

    private InMemoryExecutionTracePort trace;
    private LegalAiExecutionQueryService service;
    private PlatformExecutionProperties properties;

    @BeforeEach
    void setUp() {
        StageCodeRegistry.clearForTest();
        StageCodeRegistry.register("ANALYSIS_P05");
        trace = new InMemoryExecutionTracePort();
        properties = new PlatformExecutionProperties();
        properties.setReadEnabled(true);
        service = new LegalAiExecutionQueryService(
                trace,
                new InMemoryQualityFindingPort(),
                new InMemoryEvaluationPort(),
                new InMemoryReleaseGovernance(),
                properties);
    }

    @AfterEach
    void tearDown() {
        StageCodeRegistry.clearForTest();
    }

    @Test
    void findRunAndAggregateByType() {
        var ctx = trace.startRun(new StartRunCommand(
                new AggregateRef(AggregateTypes.CASE_ANALYSIS, "sess-1", "tenant-a", "owner-1"),
                "ANALYSIS_P05",
                "bundle-1",
                null,
                "key-1",
                null,
                null,
                null));
        assertTrue(service.findRun(ctx.runId()).isPresent());
        List<Map<String, Object>> rows =
                service.findByAggregate("tenant-a", AggregateTypes.CASE_ANALYSIS, "sess-1");
        assertEquals(1, rows.size());
        assertEquals(ctx.runId(), rows.get(0).get("runId"));
        assertEquals(AggregateTypes.CASE_ANALYSIS, rows.get(0).get("aggregateType"));

        Map<String, Object> detail = service.runDetail(ctx.runId());
        assertEquals(Boolean.TRUE, detail.get("found"));
        assertEquals("PLATFORM", detail.get("source"));
    }

    @Test
    void readDisabledBlocksQuery() {
        properties.setReadEnabled(false);
        assertThrows(IllegalStateException.class, () -> service.findRun("run-x"));
    }

    @Test
    void unknownAggregateTypeRejected() {
        assertThrows(
                IllegalArgumentException.class,
                () -> service.findByAggregate("tenant-a", "UNKNOWN", "id-1"));
    }

    @Test
    void missingRunReturnsFoundFalse() {
        Map<String, Object> detail = service.runDetail("missing-run");
        assertEquals(Boolean.FALSE, detail.get("found"));
        assertFalse(service.findRun("missing-run").isPresent());
    }
}
