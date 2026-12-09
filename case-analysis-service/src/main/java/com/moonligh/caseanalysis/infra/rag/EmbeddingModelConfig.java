package com.moonligh.caseanalysis.infra.rag;

/**
 * Embedding 模型配置（来自 legal_model_config + legal_model_provider）。
 */
public record EmbeddingModelConfig(
        Long id,
        String modelName,
        String modelKey,
        String providerKey,
        String apiKey,
        String apiEndpoint,
        String configJson,
        Integer dimensions) {
}
