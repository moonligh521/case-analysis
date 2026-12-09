package com.moonligh.caseanalysis.infra.rag;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import lombok.extern.log4j.Log4j2;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import org.springframework.util.CollectionUtils;
import org.springframework.util.StringUtils;

/**
 * 用 chunkId / vector_id 回填 legal_rag_chunk / legal_rag_document；仍失败时保留 Milvus content。
 */
@Log4j2
@Component
@RequiredArgsConstructor
public class RagChunkHydrator {

    private final JdbcTemplate jdbcTemplate;

    public List<RetrievedChunk> hydrate(List<RetrievedHit> hits) {
        if (CollectionUtils.isEmpty(hits)) {
            return List.of();
        }
        List<Long> chunkIds = hits.stream()
                .map(RetrievedHit::chunkId)
                .filter(Objects::nonNull)
                .distinct()
                .toList();
        Map<Long, ChunkRow> byChunkId = loadChunksByIds(chunkIds);

        List<String> vectorIds = hits.stream()
                .filter(h -> h.chunkId() == null || !byChunkId.containsKey(h.chunkId()))
                .map(RetrievedHit::vectorDocId)
                .filter(StringUtils::hasText)
                .distinct()
                .toList();
        Map<String, ChunkRow> byVectorId = loadChunksByVectorIds(vectorIds);

        List<Long> documentIds = new ArrayList<>();
        byChunkId.values().forEach(r -> {
            if (r.documentId() != null) {
                documentIds.add(r.documentId());
            }
        });
        byVectorId.values().forEach(r -> {
            if (r.documentId() != null) {
                documentIds.add(r.documentId());
            }
        });
        Map<Long, String> documentNames = loadDocumentNames(documentIds.stream().distinct().toList());

        List<RetrievedChunk> out = new ArrayList<>();
        int fromChunkId = 0;
        int fromVectorId = 0;
        int fromMilvusOnly = 0;
        int dropped = 0;
        for (RetrievedHit hit : hits) {
            ChunkRow row = null;
            if (hit.chunkId() != null) {
                row = byChunkId.get(hit.chunkId());
                if (row != null) {
                    fromChunkId++;
                }
            }
            if (row == null && StringUtils.hasText(hit.vectorDocId())) {
                row = byVectorId.get(hit.vectorDocId());
                if (row != null) {
                    fromVectorId++;
                }
            }
            if (row != null) {
                String content = StringUtils.hasText(row.content()) ? row.content() : hit.content();
                String metadata = StringUtils.hasText(row.metadataJson()) ? row.metadataJson() : hit.metadataJson();
                out.add(new RetrievedChunk(
                        row.id(),
                        row.documentId(),
                        documentNames.get(row.documentId()),
                        content,
                        metadata,
                        hit.score()));
                continue;
            }
            if (StringUtils.hasText(hit.content())) {
                fromMilvusOnly++;
                out.add(new RetrievedChunk(
                        hit.chunkId(), null, null, hit.content(), hit.metadataJson(), hit.score()));
            } else {
                dropped++;
                log.warn("命中无法回填且无向量正文，chunkId={}, vectorDocId={}",
                        hit.chunkId(), hit.vectorDocId());
            }
        }
        log.info("hydrate 完成，hit={}, out={}, byChunkId={}, byVectorId={}, milvusOnly={}, dropped={}, sampleSource={}",
                hits.size(), out.size(), fromChunkId, fromVectorId, fromMilvusOnly, dropped,
                fromChunkId > 0 ? "chunkId" : (fromVectorId > 0 ? "vectorId" : "milvus"));
        return out;
    }

    private Map<Long, ChunkRow> loadChunksByIds(List<Long> chunkIds) {
        if (chunkIds.isEmpty()) {
            return Map.of();
        }
        String placeholders = chunkIds.stream().map(id -> "?").collect(Collectors.joining(","));
        String sql = "SELECT id, document_id, content, metadata, vector_id FROM legal_rag_chunk WHERE id IN ("
                + placeholders + ")";
        Map<Long, ChunkRow> map = new LinkedHashMap<>();
        jdbcTemplate.query(sql, rs -> {
            ChunkRow row = mapRow(rs);
            map.put(row.id(), row);
        }, chunkIds.toArray());
        return map;
    }

    private Map<String, ChunkRow> loadChunksByVectorIds(List<String> vectorIds) {
        if (vectorIds.isEmpty()) {
            return Map.of();
        }
        String placeholders = vectorIds.stream().map(id -> "?").collect(Collectors.joining(","));
        String sql = "SELECT id, document_id, content, metadata, vector_id FROM legal_rag_chunk WHERE vector_id IN ("
                + placeholders + ")";
        Map<String, ChunkRow> map = new LinkedHashMap<>();
        try {
            jdbcTemplate.query(sql, rs -> {
                ChunkRow row = mapRow(rs);
                if (StringUtils.hasText(row.vectorId())) {
                    map.put(row.vectorId(), row);
                }
            }, vectorIds.toArray());
        } catch (Exception e) {
            log.warn("按 vector_id 回填失败（表字段或权限？）message={}", e.getMessage());
        }
        return map;
    }

    private Map<Long, String> loadDocumentNames(List<Long> documentIds) {
        if (documentIds.isEmpty()) {
            return Map.of();
        }
        String placeholders = documentIds.stream().map(id -> "?").collect(Collectors.joining(","));
        String sql = "SELECT id, name FROM legal_rag_document WHERE id IN (" + placeholders + ")";
        Map<Long, String> map = new HashMap<>();
        jdbcTemplate.query(sql, rs -> {
            map.put(rs.getLong("id"), rs.getString("name"));
        }, documentIds.toArray());
        return map;
    }

    private static ChunkRow mapRow(ResultSet rs) throws SQLException {
        return new ChunkRow(
                rs.getLong("id"),
                (Long) rs.getObject("document_id"),
                rs.getString("content"),
                rs.getString("metadata"),
                rs.getString("vector_id"));
    }

    private record ChunkRow(Long id, Long documentId, String content, String metadataJson, String vectorId) {
    }
}
