package com.moonligh.caseanalysis.service.caseanalysis.tool;

public class ToolPolicyViolationException extends IllegalStateException {
    private final String nodeCode;
    private final NodeToolPolicyResolver.Tool tool;

    public ToolPolicyViolationException(String nodeCode, NodeToolPolicyResolver.Tool tool) {
        super("TOOL_POLICY_VIOLATION: node=" + nodeCode + " tool=" + tool);
        this.nodeCode = nodeCode;
        this.tool = tool;
    }

    public String getCode() {
        return "TOOL_POLICY_VIOLATION";
    }

    public String getNodeCode() {
        return nodeCode;
    }

    public NodeToolPolicyResolver.Tool getTool() {
        return tool;
    }
}
