package com.moonligh.caseanalysis.infra.rag;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.moonligh.caseanalysis.infra.vector.StoreInstanceMilvusSettingsLoader;
import com.google.gson.JsonObject;
import io.milvus.client.MilvusServiceClient;
import io.milvus.grpc.SearchResults;
import io.milvus.param.MetricType;
import io.milvus.param.R;
import io.milvus.param.dml.SearchParam;
import io.milvus.response.SearchResultsWrapper;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import lombok.RequiredArgsConstructor;
import lombok.extern.log4j.Log4j2;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

/**
 * 在 snail-ai 已建好的 Milvus collection 上做相似度检索（只读）。
 * <p>字段对齐 Spring AI MilvusVectorStore：doc_id / content / metadata / embedding</p>
 * <p>注意：doc_id 多为 vec_ + hash（= legal_rag_chunk.vector_id），真正的 legal_rag_chunk.id 在 metadata.chunkId。</p>
 */
@Log4j2
@Component
@RequiredArgsConstructor
public class MilvusChunkSearcher {

    private static final String FIELD_DOC_ID = "doc_id";
    private static final String FIELD_CONTENT = "content";
    private static final String FIELD_METADATA = "metadata";
    private static final String FIELD_EMBEDDING = "embedding";

    private final MilvusServiceClient milvusServiceClient;
    private final StoreInstanceMilvusSettingsLoader milvusSettingsLoader;
    private final ObjectMapper objectMapper;

    public List<RetrievedHit> search(String collectionName, List<Float> vector, int topK) {
        if (!StringUtils.hasText(collectionName) || vector == null || vector.isEmpty() || topK <= 0) {
            return List.of();
        }
        try {
            String database = milvusSettingsLoader.resolve().getDatabase();
            List<String> outputFields = List.of(FIELD_DOC_ID, FIELD_CONTENT, FIELD_METADATA);
            SearchParam.Builder builder = SearchParam.newBuilder()
                    .withCollectionName(collectionName)
                    .withMetricType(MetricType.COSINE)
                    .withTopK(topK)
                    .withVectors(Collections.singletonList(vector))
                    .withVectorFieldName(FIELD_EMBEDDING)
                    .withOutFields(outputFields)
                    .withParams("{\"nprobe\":16}");
            if (StringUtils.hasText(database) && !"default".equalsIgnoreCase(database)) {
                builder.withDatabaseName(database);
            }
            R<SearchResults> response = milvusServiceClient.search(builder.build());
            if (response.getStatus() != R.Status.Success.getCode() || response.getData() == null) {
                log.warn("Milvus 检索失败，collection={}, status={}, message={}",
                        collectionName, response.getStatus(), response.getMessage());
                return List.of();
            }
            SearchResultsWrapper wrapper = new SearchResultsWrapper(response.getData().getResults());
            List<?> contentColumn = safeFieldData(wrapper, FIELD_CONTENT);
            List<?> metadataColumn = safeFieldData(wrapper, FIELD_METADATA);
            List<?> docIdColumn = safeFieldData(wrapper, FIELD_DOC_ID);

            List<RetrievedHit> hits = new ArrayList<>();
            List<SearchResultsWrapper.IDScore> scores = wrapper.getIDScore(0);
            for (int i = 0; i < scores.size(); i++) {
                SearchResultsWrapper.IDScore idScore = scores.get(i);
                String docId = firstNonBlank(
                        idScore.getStrID(),
                        asString(idScore.get(FIELD_DOC_ID)),
                        columnString(docIdColumn, i));
                String content = firstNonBlank(
                        asString(idScore.get(FIELD_CONTENT)),
                        columnString(contentColumn, i));
                String metadataJson = asMetadataJson(idScore.get(FIELD_METADATA));
                if (!StringUtils.hasText(metadataJson)) {
                    metadataJson = asMetadataJson(columnValue(metadataColumn, i));
                }
                Long chunkId = extractChunkId(docId, metadataJson);
                if (chunkId == null && i == 0) {
                    log.warn("首条命中未能解析 chunkId，docId={}, metadataPreview={}, contentLen={}",
                            docId,
                            metadataJson == null ? null : metadataJson.substring(0, Math.min(240, metadataJson.length())),
                            content == null ? 0 : content.length());
                }
                hits.add(new RetrievedHit(chunkId, docId, (double) idScore.getScore(), content, metadataJson));
            }
            long withId = hits.stream().filter(h -> h.chunkId() != null).count();
            long withDocId = hits.stream().filter(h -> StringUtils.hasText(h.vectorDocId())).count();
            long withContent = hits.stream().filter(h -> StringUtils.hasText(h.content())).count();
            log.info("Milvus 检索完成，collection={}, hitCount={}, withChunkId={}, withVectorDocId={}, withContent={}",
                    collectionName, hits.size(), withId, withDocId, withContent);
            return hits;
        } catch (Exception e) {
            log.warn("Milvus 检索异常，collection={}, message={}", collectionName, e.getMessage());
            return List.of();
        }
    }

    /**
     * snail-ai 写入：metadata.chunkId = legal_rag_chunk.id；doc_id = vec_xxxxxxxx（= legal_rag_chunk.vector_id）。
     */
    Long extractChunkId(String docId, String metadataJson) {
        Long fromMeta = parseChunkIdFromMetadata(metadataJson);
        if (fromMeta != null) {
            return fromMeta;
        }
        return parseLongFlexible(docId);
    }

    private Long parseChunkIdFromMetadata(String metadataJson) {
        if (!StringUtils.hasText(metadataJson)) {
            return null;
        }
        try {
            JsonNode root = objectMapper.readTree(metadataJson);
            if (root.isTextual()) {
                root = objectMapper.readTree(root.asText());
            }
            Long id = parseLongFlexible(root.get("chunkId"));
            if (id == null) {
                id = parseLongFlexible(root.get("chunk_id"));
            }
            if (id == null) {
                id = parseLongFlexible(root.get("id"));
            }
            return id;
        } catch (Exception e) {
            log.debug("解析 metadata.chunkId 失败: {}", e.getMessage());
            return null;
        }
    }

    private static Long parseLongFlexible(Object raw) {
        if (raw == null) {
            return null;
        }
        if (raw instanceof JsonNode node) {
            if (node.isNull()) {
                return null;
            }
            if (node.isNumber()) {
                return node.asLong();
            }
            raw = node.asText();
        }
        String s = String.valueOf(raw).trim();
        if (!StringUtils.hasText(s) || "null".equalsIgnoreCase(s) || "0".equals(s)) {
            return null;
        }
        if (s.startsWith("vec_")) {
            return null;
        }
        try {
            return Long.parseLong(s);
        } catch (NumberFormatException e) {
            return null;
        }
    }

    private String asMetadataJson(Object raw) {
        if (raw == null) {
            return null;
        }
        if (raw instanceof String s) {
            return s;
        }
        if (raw instanceof JsonObject jsonObject) {
            return jsonObject.toString();
        }
        if (raw instanceof Map<?, ?> map) {
            try {
                return objectMapper.writeValueAsString(map);
            } catch (Exception e) {
                return String.valueOf(raw);
            }
        }
        return String.valueOf(raw);
    }

    private static List<?> safeFieldData(SearchResultsWrapper wrapper, String field) {
        try {
            List<?> data = wrapper.getFieldData(field, 0);
            return data == null ? List.of() : data;
        } catch (Exception e) {
            return List.of();
        }
    }

    private static Object columnValue(List<?> column, int index) {
        if (column == null || index < 0 || index >= column.size()) {
            return null;
        }
        return column.get(index);
    }

    private static String columnString(List<?> column, int index) {
        return asString(columnValue(column, index));
    }

    private static String asString(Object raw) {
        if (raw == null) {
            return null;
        }
        String s = String.valueOf(raw);
        if (!StringUtils.hasText(s) || "null".equalsIgnoreCase(s)) {
            return null;
        }
        return s;
    }

    private static String firstNonBlank(String... values) {
        if (values == null) {
            return null;
        }
        for (String v : values) {
            if (StringUtils.hasText(v) && !"0".equals(v) && !"null".equalsIgnoreCase(v)) {
                return v;
            }
        }
        return null;
    }
}
