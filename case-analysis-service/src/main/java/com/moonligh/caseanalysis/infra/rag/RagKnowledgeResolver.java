package com.moonligh.caseanalysis.infra.rag;

import java.util.List;
import java.util.Map;
import java.util.Optional;
import lombok.RequiredArgsConstructor;
import lombok.extern.log4j.Log4j2;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

/**
 * 从主库 rag 解析知识库元数据与 Milvus collection 名（只读）。
 */
@Log4j2
@Component
@RequiredArgsConstructor
public class RagKnowledgeResolver {

    private static final String SQL = """
            SELECT id, name, embedding_model_id, vector_store_instance_id
            FROM legal_rag
            WHERE id = ?
            """;

    private static final String SQL_LIST = """
            SELECT id, name, embedding_model_id, vector_store_instance_id
            FROM legal_rag
            ORDER BY id ASC
            LIMIT 50
            """;

    private final JdbcTemplate jdbcTemplate;
    private final RagProperties ragProperties;

    /**
     * 按 rag.id 解析；不存在返回 empty。
     */
    public Optional<RagKnowledgeMeta> resolve(Long ragId) {
        if (ragId == null) {
            return Optional.empty();
        }
        try {
            List<RagKnowledgeMeta> rows = jdbcTemplate.query(SQL, (rs, rowNum) -> {
                Long id = rs.getLong("id");
                String name = rs.getString("name");
                Long embeddingModelId = (Long) rs.getObject("embedding_model_id");
                Long vectorStoreInstanceId = (Long) rs.getObject("vector_store_instance_id");
                return new RagKnowledgeMeta(
                        id,
                        name,
                        buildCollectionName(id, name),
                        embeddingModelId,
                        vectorStoreInstanceId);
            }, ragId);
            if (rows.isEmpty()) {
                log.warn("知识库不存在，ragId={}", ragId);
                return Optional.empty();
            }
            return Optional.of(rows.get(0));
        } catch (Exception e) {
            log.warn("读取知识库失败，ragId={}, message={}", ragId, e.getMessage());
            return Optional.empty();
        }
    }

    /**
     * 解析法规库配置。
     */
    public Optional<RagKnowledgeMeta> resolveStatuteKnowledge() {
        return resolve(ragProperties.getStatuteKnowledgeId());
    }

    /**
     * 解析案例库配置。
     */
    public Optional<RagKnowledgeMeta> resolveCaseKnowledge() {
        return resolve(ragProperties.getCaseKnowledgeId());
    }

    /**
     * 列出库内知识库（联调发现 id 用，不含密钥）。
     */
    public List<Map<String, Object>> listKnowledgeBrief() {
        try {
            return jdbcTemplate.query(SQL_LIST, (rs, rowNum) -> {
                Long id = rs.getLong("id");
                String name = rs.getString("name");
                return Map.<String, Object>of(
                        "id", id,
                        "name", name == null ? "" : name,
                        "collectionName", buildCollectionName(id, name),
                        "embeddingModelId", rs.getObject("embedding_model_id"),
                        "vectorStoreInstanceId", rs.getObject("vector_store_instance_id"));
            });
        } catch (Exception e) {
            log.warn("列出知识库失败，message={}", e.getMessage());
            return List.of();
        }
    }

    /**
     * collection = override 或 slug(name)_ragId 或 kb_ragId。
     */
    String buildCollectionName(Long ragId, String name) {
        Map<Long, String> overrides = ragProperties.getCollectionNameOverrides();
        if (overrides != null) {
            String override = overrides.get(ragId);
            if (StringUtils.hasText(override)) {
                return override.trim();
            }
        }
        String slug = IndexNameSlugifier.slugify(name);
        if (StringUtils.hasText(slug)) {
            return slug + "_" + ragId;
        }
        return "kb_" + ragId;
    }
}
