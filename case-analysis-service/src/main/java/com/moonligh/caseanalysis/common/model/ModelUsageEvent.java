package com.moonligh.caseanalysis.common.model;

public record ModelUsageEvent(
        String stage,
        String channel,
        String model,
        String sessionId,
        String runId,
        int promptTokens,
        int completionTokens,
        int totalTokens,
        long durationMs,
        String status,
        String errorType) {}
