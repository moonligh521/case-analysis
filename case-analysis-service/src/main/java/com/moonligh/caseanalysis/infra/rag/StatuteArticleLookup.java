package com.moonligh.caseanalysis.infra.rag;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import lombok.RequiredArgsConstructor;
import lombok.extern.log4j.Log4j2;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

/**
 * 按法规名 + 条号查证：优先 MCP 精确取条，失败再查 legal_rag_chunk。
 */
@Log4j2
@Component
@RequiredArgsConstructor
public class StatuteArticleLookup {

    private final JdbcTemplate jdbcTemplate;
    private final RagKnowledgeResolver ragKnowledgeResolver;
    private final ObjectMapper objectMapper;
    private final StatuteExactArticleClient exactArticleClient;

    /**
     * 法条库中是否存在该法名+条号（metadata 模糊匹配）。
     */
    public boolean exists(String lawName, String articleNo) {
        return findContent(lawName, articleNo).isPresent();
    }

    /**
     * 按法名+条号取条文正文（供主张—依据语义核验）。
     */
    public Optional<String> findContent(String lawName, String articleNo) {
        return findArticle(lawName, articleNo).map(StatuteHit::content);
    }

    /**
     * 按法名+条号取条文（含 chunkId），供必选条 merge。
     */
    public Optional<StatuteHit> findArticle(String lawName, String articleNo) {
        if (!StringUtils.hasText(lawName) || !StringUtils.hasText(articleNo)) {
            return Optional.empty();
        }
        if (exactArticleClient != null) {
            try {
                Optional<StatuteHit> exact = exactArticleClient.findExact(lawName, articleNo);
                if (exact.isPresent() && StringUtils.hasText(exact.get().content())) {
                    return exact;
                }
            } catch (Exception e) {
                log.warn("MCP 精确取条失败，回落 legal_rag_chunk，law={}, article={}, message={}",
                        lawName, articleNo, e.getMessage());
            }
        }
        return findFromRagChunk(lawName, articleNo);
    }

    private Optional<StatuteHit> findFromRagChunk(String lawName, String articleNo) {
        Optional<RagKnowledgeMeta> knowledge = ragKnowledgeResolver.resolveStatuteKnowledge();
        if (knowledge.isEmpty()) {
            return Optional.empty();
        }
        Long ragId = knowledge.get().ragId();
        String law = lawName.trim();
        String article = articleNo.trim();
        String sql = """
                SELECT id, metadata, content FROM legal_rag_chunk
                WHERE rag_id = ?
                  AND metadata LIKE ?
                  AND (metadata LIKE ? OR metadata LIKE ? OR metadata LIKE ?)
                LIMIT 20
                """;
        String lawLike = "%" + law + "%";
        String art1 = "%" + article + "%";
        String art2 = "%\"article_number\"%" + digitsOnly(article) + "%";
        String art3 = "%" + toChineseArticleHint(article) + "%";
        try {
            List<ChunkHit> hits = new ArrayList<>();
            jdbcTemplate.query(sql, rs -> {
                hits.add(new ChunkHit(
                        rs.getLong("id"),
                        rs.getString("metadata"),
                        rs.getString("content")));
            }, ragId, lawLike, art1, art2, art3);
            for (ChunkHit hit : hits) {
                if (matches(hit.metadata(), law, article) && StringUtils.hasText(hit.content())) {
                    return Optional.of(toHit(hit, law, article));
                }
            }
            for (ChunkHit hit : hits) {
                if (matches(hit.metadata(), law, article)) {
                    if (!StringUtils.hasText(hit.content())) {
                        continue;
                    }
                    return Optional.of(toHit(hit, law, article));
                }
            }
        } catch (Exception e) {
            log.warn("法条库查证失败，law={}, article={}, message={}", law, article, e.getMessage());
        }
        return Optional.empty();
    }

    private StatuteHit toHit(ChunkHit hit, String lawHint, String articleHint) {
        String displayArt = normalizeArticleNo(articleHint);
        return new StatuteHit(hit.id(), lawHint, displayArt, hit.content().trim());
    }

    private static String normalizeArticleNo(String articleNo) {
        String digits = digitsOnly(articleNo);
        if (!StringUtils.hasText(digits)) {
            return articleNo == null ? "" : articleNo.trim();
        }
        try {
            return "第" + ChineseArticleNumbers.toChinese(Integer.parseInt(digits)) + "条";
        } catch (NumberFormatException e) {
            return "第" + digits + "条";
        }
    }

    public record StatuteHit(Long chunkId, String lawName, String articleNo, String content) {
    }

    private record ChunkHit(Long id, String metadata, String content) {
    }

    private boolean matches(String metadataJson, String lawName, String articleNo) {
        if (!StringUtils.hasText(metadataJson)) {
            return false;
        }
        try {
            JsonNode meta = objectMapper.readTree(metadataJson);
            String name = text(meta, "law_name");
            if (!StringUtils.hasText(name)) {
                name = text(meta, "lawName");
            }
            String art = text(meta, "article_number");
            if (!StringUtils.hasText(art)) {
                art = text(meta, "articleNo");
            }
            if (!StringUtils.hasText(name) || !StringUtils.hasText(art)) {
                // 退化：全文包含
                return metadataJson.contains(lawName) && metadataJson.contains(digitsOnly(articleNo));
            }
            boolean lawOk = name.contains(lawName) || lawName.contains(name.replace("中华人民共和国", ""));
            String d1 = digitsOnly(art);
            String d2 = digitsOnly(articleNo);
            boolean artOk = art.contains(articleNo) || articleNo.contains(art)
                    || (StringUtils.hasText(d1) && d1.equals(d2));
            return lawOk && artOk;
        } catch (Exception e) {
            return metadataJson.contains(lawName) && metadataJson.contains(digitsOnly(articleNo));
        }
    }

    private static String text(JsonNode meta, String field) {
        if (meta == null || !meta.has(field) || meta.get(field).isNull()) {
            return null;
        }
        String v = meta.get(field).asText();
        return StringUtils.hasText(v) ? v : null;
    }

    public static String digitsOnly(String articleNo) {
        if (articleNo == null) {
            return "";
        }
        StringBuilder sb = new StringBuilder();
        for (char c : articleNo.toCharArray()) {
            if (c >= '0' && c <= '9') {
                sb.append(c);
            }
        }
        if (sb.length() > 0) {
            return sb.toString();
        }
        // 尝试中文数字 → 阿拉伯（简单常见条号）
        return ChineseArticleNumbers.toDigits(articleNo);
    }

    private static String toChineseArticleHint(String articleNo) {
        String digits = digitsOnly(articleNo);
        if (!StringUtils.hasText(digits)) {
            return articleNo == null ? "" : articleNo;
        }
        try {
            return ChineseArticleNumbers.toChinese(Integer.parseInt(digits));
        } catch (NumberFormatException e) {
            return articleNo;
        }
    }
}
