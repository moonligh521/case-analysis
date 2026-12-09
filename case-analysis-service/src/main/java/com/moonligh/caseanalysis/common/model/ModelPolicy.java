package com.moonligh.caseanalysis.common.model;

import java.time.Duration;

/**
 * 模型调用策略。timeout / 连接池参数对齐现有 LLM HTTP 客户端，不得在调用侧静默改写。
 */
public record ModelPolicy(
        double temperature,
        Duration timeout,
        int maxAttempts,
        int maxTokens,
        boolean jsonOutput,
        int maxConnectionsPerDestination,
        int maxQueuedPerDestination) {

    public static final Duration DEFAULT_TIMEOUT = Duration.ofSeconds(300);

    public static ModelPolicy caseAnalysis(String nodeCode) {
        int maxTokens = "P04".equals(nodeCode) || "P05".equals(nodeCode) ? 2000 : 0;
        return new ModelPolicy(0.0, DEFAULT_TIMEOUT, 1, maxTokens, false, 8, 16);
    }
}
