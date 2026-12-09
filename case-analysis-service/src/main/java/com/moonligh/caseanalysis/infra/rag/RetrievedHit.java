package com.moonligh.caseanalysis.infra.rag;

/**
 * Milvus 召回的原始命中。
 * <p>{@code vectorDocId} 对应写入时的 doc_id（多为 {@code vec_} + hash），可与 {@code legal_rag_chunk.vector_id} 对齐回填。</p>
 */
public record RetrievedHit(
        Long chunkId,
        String vectorDocId,
        Double score,
        String content,
        String metadataJson) {
}
