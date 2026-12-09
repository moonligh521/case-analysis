package com.moonligh.caseanalysis.common.skills;

import java.util.List;

public record PromptResolveCommand(
        String sessionId,
        String workflowCode,
        String nodeCode,
        String causeCode,
        String causeName,
        List<String> overlayWorkflows) {

    public PromptResolveCommand {
        sessionId = sessionId == null ? "" : sessionId.trim();
        workflowCode = workflowCode == null ? "" : workflowCode;
        nodeCode = nodeCode == null ? "" : nodeCode;
        causeCode = causeCode == null ? "" : causeCode;
        causeName = causeName == null ? "" : causeName;
        overlayWorkflows = overlayWorkflows == null ? List.of() : List.copyOf(overlayWorkflows);
    }

    public String pinKey() {
        return workflowCode + "|" + nodeCode + "|" + causeCode + "|" + String.join(",", overlayWorkflows);
    }
}
