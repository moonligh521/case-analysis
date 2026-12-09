package com.moonligh.caseanalysis.infra.caseanalysis;

import com.fasterxml.jackson.databind.ObjectMapper;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

@Repository
@RequiredArgsConstructor
public class P03NarrativeCacheRepository {

    private final JdbcTemplate jdbc;
    private final ObjectMapper objectMapper;

    public Optional<String> findValid(String cacheKey, Instant now) {
        List<String> rows = jdbc.query(
                """
                SELECT output_json FROM legal_case_analysis_p03_cache
                WHERE cache_key=? AND expire_at>?
                """,
                (rs, row) -> rs.getString(1),
                cacheKey,
                java.sql.Timestamp.from(now));
        if (rows.isEmpty() || rows.get(0) == null) {
            return Optional.empty();
        }
        return Optional.of(rows.get(0));
    }

    public void upsert(
            String cacheKey,
            String promptVersion,
            String modelId,
            String outputJson,
            Map<String, Object> qualityMeta,
            Instant expireAt) {
        jdbc.update(
                """
                INSERT INTO legal_case_analysis_p03_cache
                  (cache_key, prompt_version, model_id, output_json, quality_meta_json, expire_at)
                VALUES (?, ?, ?, CAST(? AS JSON), CAST(? AS JSON), ?)
                ON DUPLICATE KEY UPDATE
                  prompt_version=VALUES(prompt_version),
                  model_id=VALUES(model_id),
                  output_json=VALUES(output_json),
                  quality_meta_json=VALUES(quality_meta_json),
                  expire_at=VALUES(expire_at),
                  created_at=CURRENT_TIMESTAMP(3)
                """,
                cacheKey,
                promptVersion,
                modelId,
                outputJson,
                json(qualityMeta),
                java.sql.Timestamp.from(expireAt));
    }

    public void delete(String cacheKey) {
        jdbc.update("DELETE FROM legal_case_analysis_p03_cache WHERE cache_key=?", cacheKey);
    }

    public int deleteExpired(Instant now) {
        return jdbc.update(
                "DELETE FROM legal_case_analysis_p03_cache WHERE expire_at<=?",
                java.sql.Timestamp.from(now));
    }

    private String json(Object value) {
        try {
            return objectMapper.writeValueAsString(value == null ? Map.of() : value);
        } catch (Exception e) {
            throw new IllegalArgumentException("P03 cache meta 序列化失败", e);
        }
    }
}
