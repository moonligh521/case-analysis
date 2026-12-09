package com.moonligh.caseanalysis.infra.rag;

/**
 * 回填后的 chunk。
 */
public record RetrievedChunk(
        Long chunkId,
        Long documentId,
        String documentName,
        String content,
        String metadataJson,
        Double score) {
}
