package com.moonligh.caseanalysis.infra.rag;

/**
 * 知识库只读元数据（来自主库 rag）。
 */
public record RagKnowledgeMeta(
        Long ragId,
        String name,
        String collectionName,
        Long embeddingModelId,
        Long vectorStoreInstanceId) {
}
