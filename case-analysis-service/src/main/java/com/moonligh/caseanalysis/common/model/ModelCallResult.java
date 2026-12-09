package com.moonligh.caseanalysis.common.model;

public record ModelCallResult(
        String content,
        String model,
        long durationMs,
        int promptTokens,
        int completionTokens,
        int totalTokens) {

    public static ModelCallResult of(String content, String model, long durationMs) {
        return new ModelCallResult(content == null ? "" : content, model, durationMs, 0, 0, 0);
    }
}
