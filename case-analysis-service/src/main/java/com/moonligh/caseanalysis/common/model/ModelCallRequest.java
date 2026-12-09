package com.moonligh.caseanalysis.common.model;

import java.util.List;

public record ModelCallRequest(
        String nodeCode,
        Long modelId,
        String model,
        String systemPrompt,
        String userPrompt,
        ModelPolicy policy,
        String sessionId,
        String runId,
        String promptSnapshotId,
        List<Object> toolObjects) {

    public ModelCallRequest {
        toolObjects = toolObjects == null ? List.of() : List.copyOf(toolObjects);
        policy = policy == null ? ModelPolicy.caseAnalysis(nodeCode) : policy;
    }

    public static ModelCallRequest text(
            String nodeCode,
            Long modelId,
            String model,
            String systemPrompt,
            String userPrompt,
            String sessionId,
            List<Object> toolObjects) {
        return new ModelCallRequest(
                nodeCode,
                modelId,
                model,
                systemPrompt,
                userPrompt,
                ModelPolicy.caseAnalysis(nodeCode),
                sessionId,
                null,
                null,
                toolObjects);
    }
}
