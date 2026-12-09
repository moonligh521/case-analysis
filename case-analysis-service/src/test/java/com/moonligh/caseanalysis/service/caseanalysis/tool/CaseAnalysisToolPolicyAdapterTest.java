package com.moonligh.caseanalysis.service.caseanalysis.tool;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import com.moonligh.caseanalysis.analysis.execution.CaseAnalysisExecutionBridge;
import com.moonligh.caseanalysis.analysis.execution.ExecutionObservabilityProperties;
import com.moonligh.caseanalysis.analysis.execution.ExecutionTraceScope;
import com.moonligh.consult.framework.runtime.contract.StageCodeRegistry;
import com.moonligh.consult.framework.runtime.contract.ToolDecision;
import com.moonligh.consult.framework.runtime.tools.InMemoryToolAuthorizationPort;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

class CaseAnalysisToolPolicyAdapterTest {

    @AfterEach
    void clear() {
        StageCodeRegistry.clearForTest();
        new ExecutionTraceScope(new ExecutionObservabilityProperties(), null).close();
    }

    @Test
    void p03AndP08AndP11RetrievalAreDenied() {
        InMemoryToolAuthorizationPort port = new InMemoryToolAuthorizationPort();
        CaseAnalysisExecutionBridge.ensureStageCodes();
        ExecutionTraceScope scope = new ExecutionTraceScope(new ExecutionObservabilityProperties(), null);
        CaseAnalysisToolPolicyAdapter adapter =
                new CaseAnalysisToolPolicyAdapter(new NodeToolPolicyResolver(), port, scope, true);
        scope.openTrace("s1", "a1", "STEP1_NEXT");
        scope.attachExistingRun("run-1", "P03");
        assertThrows(ToolPolicyViolationException.class, adapter::requireRetrieval);
        scope.attachExistingRun("run-1", "P08");
        assertThrows(ToolPolicyViolationException.class, adapter::requireRetrieval);
        scope.attachExistingRun("run-1", "P11");
        assertThrows(ToolPolicyViolationException.class,
                () -> adapter.require(NodeToolPolicyResolver.Tool.REPAIR, 1, 0));
        assertEquals(0, port.receipts().size());
        scope.close();
    }

    @Test
    void p04RetrievalAllowedAndRecorded() {
        InMemoryToolAuthorizationPort port = new InMemoryToolAuthorizationPort();
        CaseAnalysisExecutionBridge.ensureStageCodes();
        port.allow("ANALYSIS_P04", CaseAnalysisToolPolicyAdapter.TOOL_RETRIEVAL, "SEARCH");
        ExecutionTraceScope scope = new ExecutionTraceScope(new ExecutionObservabilityProperties(), null);
        CaseAnalysisToolPolicyAdapter adapter =
                new CaseAnalysisToolPolicyAdapter(new NodeToolPolicyResolver(), port, scope, true);
        scope.openTrace("s1", "a1", "STEP2_NEXT");
        scope.attachExistingRun("run-1", "P04");
        adapter.requireRetrieval();
        assertEquals(1, port.receipts().size());
        assertEquals(ToolDecision.ALLOW, port.receipts().get(0).decision());
        scope.close();
    }

    @Test
    void missingContextDeniedInProduction() {
        CaseAnalysisToolPolicyAdapter adapter = new CaseAnalysisToolPolicyAdapter(
                new NodeToolPolicyResolver(), new InMemoryToolAuthorizationPort(), null, true);
        ToolPolicyViolationException ex = assertThrows(
                ToolPolicyViolationException.class, adapter::requireRetrieval);
        assertEquals("TOOL_POLICY_VIOLATION", ex.getCode());
    }

    @Test
    void unregisteredToolDeniedEvenOnAllowedNode() {
        InMemoryToolAuthorizationPort port = new InMemoryToolAuthorizationPort();
        CaseAnalysisExecutionBridge.ensureStageCodes();
        ExecutionTraceScope scope = new ExecutionTraceScope(new ExecutionObservabilityProperties(), null);
        CaseAnalysisToolPolicyAdapter adapter =
                new CaseAnalysisToolPolicyAdapter(new NodeToolPolicyResolver(), port, scope, true);
        scope.openTrace("s1", "a1", "STEP2_NEXT");
        scope.attachExistingRun("run-1", "P04");
        assertThrows(ToolPolicyViolationException.class, adapter::requireRetrieval);
        assertEquals(1, port.receipts().size());
        assertEquals(ToolDecision.TOOL_POLICY_VIOLATION, port.receipts().get(0).decision());
        scope.close();
    }

    @Test
    void overBudgetDenied() {
        InMemoryToolAuthorizationPort port = new InMemoryToolAuthorizationPort();
        CaseAnalysisExecutionBridge.ensureStageCodes();
        port.allow("ANALYSIS_P04", CaseAnalysisToolPolicyAdapter.TOOL_RETRIEVAL, "SEARCH");
        ExecutionTraceScope scope = new ExecutionTraceScope(new ExecutionObservabilityProperties(), null);
        CaseAnalysisToolPolicyAdapter adapter =
                new CaseAnalysisToolPolicyAdapter(new NodeToolPolicyResolver(), port, scope, true);
        scope.openTrace("s1", "a1", "STEP2_NEXT");
        scope.attachExistingRun("run-1", "P04");
        assertThrows(
                ToolPolicyViolationException.class,
                () -> adapter.require(NodeToolPolicyResolver.Tool.RETRIEVAL, 99, 0));
        scope.close();
    }
}
