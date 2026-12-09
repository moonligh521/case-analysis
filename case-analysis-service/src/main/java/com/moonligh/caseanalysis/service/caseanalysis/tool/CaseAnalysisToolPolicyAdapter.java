package com.moonligh.caseanalysis.service.caseanalysis.tool;

import com.moonligh.caseanalysis.analysis.execution.CaseAnalysisExecutionBridge;
import com.moonligh.caseanalysis.analysis.execution.ExecutionTraceScope;
import com.moonligh.consult.framework.runtime.contract.ExecutionContext;
import com.moonligh.consult.framework.runtime.contract.ToolDecision;
import com.moonligh.consult.framework.runtime.tools.ToolAuthorization;
import com.moonligh.consult.framework.runtime.tools.ToolAuthorizationPort;
import com.moonligh.consult.framework.runtime.tools.ToolRequest;
import java.util.Map;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

/**
 * 案情工具授权适配器。领域节点规则先判断，再经 ToolAuthorizationPort，拒绝写收据。
 */
@Component
public class CaseAnalysisToolPolicyAdapter {

    public static final String TOOL_RETRIEVAL = "CASE_ANALYSIS_RETRIEVAL";
    public static final String TOOL_OCR = "CASE_ANALYSIS_OCR";
    public static final String TOOL_REPAIR = "CASE_ANALYSIS_REPAIR";

    private final NodeToolPolicyResolver nodes;
    private final ToolAuthorizationPort tools;
    private final ExecutionTraceScope traceScope;
    private final boolean productionDenyMissingContext;

    @Autowired
    public CaseAnalysisToolPolicyAdapter(
            NodeToolPolicyResolver nodes,
            @Autowired(required = false) ToolAuthorizationPort tools,
            @Autowired(required = false) ExecutionTraceScope traceScope) {
        this(nodes, tools, traceScope, true);
    }

    public CaseAnalysisToolPolicyAdapter(
            NodeToolPolicyResolver nodes,
            ToolAuthorizationPort tools,
            ExecutionTraceScope traceScope,
            boolean productionDenyMissingContext) {
        this.nodes = nodes == null ? new NodeToolPolicyResolver() : nodes;
        this.tools = tools;
        this.traceScope = traceScope;
        this.productionDenyMissingContext = productionDenyMissingContext;
    }

    public void requireRetrieval() {
        require(NodeToolPolicyResolver.Tool.RETRIEVAL, 1, 0L);
    }

    public void require(NodeToolPolicyResolver.Tool tool, int requestedCalls, long requestedBytes) {
        ExecutionTraceScope.Handle handle = traceScope == null ? ExecutionTraceScope.Handle.empty() : traceScope.current();
        String nodeCode = handle.nodeCode();
        nodes.require(nodeCode, tool);
        ExecutionContext context = resolveContext(handle, nodeCode);
        if (tools == null) {
            return;
        }
        ToolRequest request = new ToolRequest(
                toolCode(tool),
                action(tool),
                "case-analysis",
                requestedCalls,
                requestedBytes,
                Map.of("node", String.valueOf(nodeCode), "safe", "true"));
        ToolAuthorization auth = tools.authorize(context, request);
        tools.record(context, request, auth);
        if (auth == null || auth.decision() != ToolDecision.ALLOW) {
            throw new ToolPolicyViolationException(nodeCode, tool);
        }
    }

    private ExecutionContext resolveContext(ExecutionTraceScope.Handle handle, String nodeCode) {
        if (handle != null && StringUtils.hasText(handle.runId()) && StringUtils.hasText(handle.traceId())) {
            return CaseAnalysisExecutionBridge.context(handle, null, handle.releaseBundleId());
        }
        if (!productionDenyMissingContext) {
            return CaseAnalysisExecutionBridge.testFixtureContext("fixture", nodeCode);
        }
        throw new ToolPolicyViolationException(nodeCode, NodeToolPolicyResolver.Tool.RETRIEVAL);
    }

    static String toolCode(NodeToolPolicyResolver.Tool tool) {
        return switch (tool) {
            case OCR -> TOOL_OCR;
            case RETRIEVAL -> TOOL_RETRIEVAL;
            case REPAIR -> TOOL_REPAIR;
        };
    }

    static String action(NodeToolPolicyResolver.Tool tool) {
        return switch (tool) {
            case OCR -> "EXTRACT";
            case RETRIEVAL -> "SEARCH";
            case REPAIR -> "REPAIR";
        };
    }
}
