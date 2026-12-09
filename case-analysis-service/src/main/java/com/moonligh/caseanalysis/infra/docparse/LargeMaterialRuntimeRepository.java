package com.moonligh.caseanalysis.infra.docparse;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.core.type.TypeReference;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.Map;
import java.util.List;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

/**
 * 超大材料的可恢复运行时存储。原文按页段保存，模型输入只保存引用；任何重试均可从该引用恢复。
 * 表由 docs/superpowers/sql/57-case-analysis-large-material-runtime.sql 创建。
 */
@Repository
@RequiredArgsConstructor
public class LargeMaterialRuntimeRepository {
    static final String OCR_EXECUTABLE_STATES = "'QUEUED','PENDING'";
    /**
     * 与 legal_material_page_segment.material_version 对齐。
     * 当前指纹为 extractor|type|promptVer|sha256，约 132 字；128 会截断导致确认材料 500。
     */
    public static final int MATERIAL_VERSION_MAX_CHARS = 256;

    /**
     * 去重键是 {@code TYPE:sha256}，固定不超过 80 字；引文只进 quote_text / payload_json。
     */
    public static final int FACT_KEY_MAX_CHARS = 80;

    private final JdbcTemplate jdbc;
    private final ObjectMapper objectMapper;

    public List<PageSegment> replaceSegments(String attachmentId, String materialVersion, List<PageSegment> segments) {
        if (segments == null || segments.isEmpty()) return List.of();
        for (PageSegment source : segments) {
            String id = source.segmentId() == null ? UUID.randomUUID().toString().replace("-", "") : source.segmentId();
            jdbc.update("""
                    INSERT INTO legal_material_page_segment(segment_id,attachment_id,material_version,page_from,page_to,segment_no,source_hash,source_text,status,coverage_json)
                    VALUES(?,?,?,?,?,?,?,?,?,CAST(? AS JSON))
                    ON DUPLICATE KEY UPDATE source_hash=VALUES(source_hash),source_text=VALUES(source_text),status=VALUES(status),coverage_json=VALUES(coverage_json)
                    """, id, attachmentId, materialVersion, source.pageFrom(), source.pageTo(), source.segmentNo(), source.sourceHash(),
                    source.sourceText(), source.status() == null ? "QUEUED" : source.status(), json(source.coverage()));
        }
        return segments;
    }

    public List<PageSegment> findSegments(String attachmentId, String materialVersion) {
        return jdbc.query("""
                SELECT segment_id,segment_no,page_from,page_to,source_hash,source_text,status,coverage_json
                FROM legal_material_page_segment WHERE attachment_id=? AND material_version=? ORDER BY segment_no
                """, (rs, row) -> new PageSegment(rs.getString("segment_id"), rs.getInt("segment_no"),
                rs.getInt("page_from"), rs.getInt("page_to"), rs.getString("source_hash"), rs.getString("source_text"),
                rs.getString("status"), readJson(rs.getString("coverage_json"))), attachmentId, materialVersion);
    }

    public void replaceAtomicFacts(String attachmentId, String materialVersion, String segmentId, List<AtomicFact> facts) {
        jdbc.update("DELETE FROM legal_material_atomic_fact WHERE attachment_id=? AND material_version=? AND segment_id=?",
                attachmentId, materialVersion, segmentId);
        // 同段可能产出相同内容指纹；全局主键下二次 INSERT 会 Duplicate entry。
        java.util.LinkedHashMap<String, AtomicFact> unique = new java.util.LinkedHashMap<>();
        for (AtomicFact fact : facts == null ? List.<AtomicFact>of() : facts) {
            if (fact == null) {
                continue;
            }
            String factId = sha256(attachmentId + "|" + materialVersion + "|" + segmentId + "|" + fact.factId())
                    .substring(0, 48);
            unique.putIfAbsent(factId, fact);
        }
        for (java.util.Map.Entry<String, AtomicFact> e : unique.entrySet()) {
            AtomicFact fact = e.getValue();
            jdbc.update("""
                    INSERT INTO legal_material_atomic_fact(fact_id,attachment_id,material_version,segment_id,fact_type,fact_key,payload_json,page_from,page_to,quote_text,confidence,status)
                    VALUES(?,?,?,?,?,?,CAST(? AS JSON),?,?,?,?,?)
                    ON DUPLICATE KEY UPDATE
                      attachment_id=VALUES(attachment_id),
                      material_version=VALUES(material_version),
                      segment_id=VALUES(segment_id),
                      fact_type=VALUES(fact_type),
                      fact_key=VALUES(fact_key),
                      payload_json=VALUES(payload_json),
                      page_from=VALUES(page_from),
                      page_to=VALUES(page_to),
                      quote_text=VALUES(quote_text),
                      confidence=VALUES(confidence),
                      status=VALUES(status)
                    """, e.getKey(), attachmentId, materialVersion, segmentId, fact.factType(), digestFactKey(fact.factType(), fact.factKey()),
                    json(fact.payload()), fact.pageFrom(), fact.pageTo(), fact.quoteText(), fact.confidence(), fact.status());
        }
        jdbc.update("UPDATE legal_material_page_segment SET status='SUCCEEDED',attempt_count=attempt_count+1 WHERE segment_id=?", segmentId);
    }

    public List<AtomicFact> findFacts(String attachmentId, String materialVersion, List<String> factIds, int limit) {
        if (factIds == null || factIds.isEmpty()) return List.of();
        String placeholders = String.join(",", java.util.Collections.nCopies(factIds.size(), "?"));
        List<Object> args = new ArrayList<>(); args.add(attachmentId); args.add(materialVersion); args.addAll(factIds); args.add(Math.max(1, limit));
        return jdbc.query("SELECT fact_id,fact_type,fact_key,payload_json,page_from,page_to,quote_text,confidence,status FROM legal_material_atomic_fact WHERE attachment_id=? AND material_version=? AND fact_id IN (" + placeholders + ") ORDER BY page_from LIMIT ?",
                (rs, row) -> new AtomicFact(rs.getString("fact_id"), rs.getString("fact_type"), rs.getString("fact_key"),
                        readJson(rs.getString("payload_json")), rs.getInt("page_from"), rs.getInt("page_to"),
                        rs.getString("quote_text"), rs.getBigDecimal("confidence"), rs.getString("status")), args.toArray());
    }

    /**
     * 新案情链路的唯一材料输入：按附件版本读取原子事实，而不是回读旧材料卡或 OCR 全文。
     */
    public List<AtomicFact> findFacts(String attachmentId, String materialVersion) {
        return jdbc.query("SELECT fact_id,fact_type,fact_key,payload_json,page_from,page_to,quote_text,confidence,status "
                        + "FROM legal_material_atomic_fact WHERE attachment_id=? AND material_version=? ORDER BY page_from,fact_id",
                (rs, row) -> new AtomicFact(rs.getString("fact_id"), rs.getString("fact_type"), rs.getString("fact_key"),
                        readJson(rs.getString("payload_json")), rs.getInt("page_from"), rs.getInt("page_to"),
                        rs.getString("quote_text"), rs.getBigDecimal("confidence"), rs.getString("status")),
                attachmentId, materialVersion);
    }

    /** 供 P03 map/reduce 和 P04-P11 精确取证使用的可审计事实包；保留 factId、页码和最小引文。 */
    public String factPackJson(String attachmentId, String materialVersion) {
        List<Map<String, Object>> facts = new ArrayList<>();
        for (AtomicFact fact : findFacts(attachmentId, materialVersion)) {
            Map<String, Object> row = new java.util.LinkedHashMap<>();
            row.put("factId", fact.factId()); row.put("type", fact.factType()); row.put("key", fact.factKey());
            row.put("pageFrom", fact.pageFrom()); row.put("pageTo", fact.pageTo());
            row.put("quote", fact.quoteText() == null ? "" : fact.quoteText());
            row.put("confidence", fact.confidence()); row.put("status", fact.status() == null ? "" : fact.status());
            row.put("payload", fact.payload());
            facts.add(row);
        }
        return json(Map.of("attachmentId", attachmentId, "materialVersion", materialVersion, "facts", facts));
    }

    /** 证据工具按 factId 回取，严禁退化为整包字符串 contains。 */
    public List<AtomicFact> findFactsByIds(List<String> factIds, int limit) {
        if (factIds == null || factIds.isEmpty()) return List.of();
        String placeholders = String.join(",", java.util.Collections.nCopies(factIds.size(), "?"));
        List<Object> args = new ArrayList<>(factIds); args.add(Math.max(1, limit));
        return jdbc.query("SELECT fact_id,fact_type,fact_key,payload_json,page_from,page_to,quote_text,confidence,status FROM legal_material_atomic_fact WHERE fact_id IN (" + placeholders + ") ORDER BY page_from LIMIT ?",
                (rs, row) -> new AtomicFact(rs.getString("fact_id"), rs.getString("fact_type"), rs.getString("fact_key"),
                        readJson(rs.getString("payload_json")), rs.getInt("page_from"), rs.getInt("page_to"),
                        rs.getString("quote_text"), rs.getBigDecimal("confidence"), rs.getString("status")), args.toArray());
    }

    public List<String> findFactIdsForAttachments(List<String> attachmentIds, int limit) {
        if (attachmentIds == null || attachmentIds.isEmpty()) return List.of();
        String placeholders = String.join(",", java.util.Collections.nCopies(attachmentIds.size(), "?"));
        List<Object> args = new ArrayList<>(attachmentIds); args.add(Math.max(1, limit));
        return jdbc.query("SELECT fact_id FROM legal_material_atomic_fact WHERE attachment_id IN (" + placeholders + ") ORDER BY page_from,fact_id LIMIT ?",
                (rs, row) -> rs.getString(1), args.toArray());
    }

    /** 下游准入仅接受完整或明确降级接受的材料；不存在记录表示历史附件，交由兼容路径处理。 */
    public String coverageStatus(String attachmentId, String materialVersion) {
        String sql = materialVersion == null || materialVersion.isBlank()
                ? "SELECT status FROM legal_material_coverage WHERE attachment_id=? ORDER BY update_dt DESC LIMIT 1"
                : "SELECT status FROM legal_material_coverage WHERE attachment_id=? AND material_version=?";
        Object[] args = materialVersion == null || materialVersion.isBlank() ? new Object[]{attachmentId} : new Object[]{attachmentId, materialVersion};
        List<String> rows = jdbc.query(sql, (rs, row) -> rs.getString(1), args);
        return rows.isEmpty() ? null : rows.get(0);
    }

    /** 读取覆盖率 meta（required_fact_json），供前端展示质量告警。 */
    @SuppressWarnings("unchecked")
    public Map<String, Object> coverageMeta(String attachmentId, String materialVersion) {
        String sql = materialVersion == null || materialVersion.isBlank()
                ? "SELECT required_fact_json FROM legal_material_coverage WHERE attachment_id=? ORDER BY update_dt DESC LIMIT 1"
                : "SELECT required_fact_json FROM legal_material_coverage WHERE attachment_id=? AND material_version=?";
        Object[] args = materialVersion == null || materialVersion.isBlank()
                ? new Object[]{attachmentId}
                : new Object[]{attachmentId, materialVersion};
        List<String> rows = jdbc.query(sql, (rs, row) -> rs.getString(1), args);
        if (rows.isEmpty() || rows.get(0) == null) {
            return Map.of();
        }
        Object parsed = readJson(rows.get(0));
        if (parsed instanceof Map<?, ?> map) {
            return (Map<String, Object>) map;
        }
        return Map.of();
    }

    public void createOcrShards(String attachmentId, String storageKey, int pageTotal, int pagesPerShard) {
        int size = Math.max(1, pagesPerShard);
        for (int from = 1; from <= pageTotal; from += size) {
            int to = Math.min(pageTotal, from + size - 1);
            String id = UUID.randomUUID().toString().replace("-", "");
            jdbc.update("INSERT INTO legal_material_ocr_shard(shard_id,attachment_id,storage_key,page_from,page_to,status) VALUES(?,?,?,?,?,'QUEUED') ON DUPLICATE KEY UPDATE storage_key=VALUES(storage_key),status=IF(status='SUCCEEDED',status,'QUEUED'),error_message=NULL",
                    id, attachmentId, storageKey, from, to);
        }
    }

    public List<OcrQueueItem> findRecoverableOcrAttachments(int limit) {
        return jdbc.query(("""
                SELECT s.attachment_id,COALESCE(MAX(a.file_name),'未命名.pdf'),MAX(s.page_to)
                FROM legal_material_ocr_shard s
                LEFT JOIN legal_material_attachment a
                  ON a.attachment_id COLLATE utf8mb4_unicode_ci = s.attachment_id COLLATE utf8mb4_unicode_ci
                WHERE s.status IN (%s)
                   OR (s.status='RUNNING' AND s.lease_until<CURRENT_TIMESTAMP(3))
                GROUP BY s.attachment_id
                ORDER BY MIN(s.create_dt)
                LIMIT ?
                """).formatted(OCR_EXECUTABLE_STATES),
                (rs, row) -> new OcrQueueItem(rs.getString(1), rs.getString(2), rs.getInt(3)),
                Math.max(1, limit));
    }

    public OcrQueueItem findRecoverableOcrAttachment(String attachmentId) {
        return jdbc.query(("""
                SELECT s.attachment_id,COALESCE(MAX(a.file_name),'未命名.pdf'),MAX(s.page_to)
                FROM legal_material_ocr_shard s
                LEFT JOIN legal_material_attachment a
                  ON a.attachment_id COLLATE utf8mb4_unicode_ci = s.attachment_id COLLATE utf8mb4_unicode_ci
                WHERE s.attachment_id=?
                  AND (s.status IN (%s)
                    OR (s.status='RUNNING' AND s.lease_until<CURRENT_TIMESTAMP(3)))
                GROUP BY s.attachment_id
                """).formatted(OCR_EXECUTABLE_STATES),
                (rs, row) -> new OcrQueueItem(rs.getString(1), rs.getString(2), rs.getInt(3)),
                attachmentId).stream().findFirst().orElse(null);
    }

    /** 同一附件的待执行页段采用租约领取，支持进程重启后的续跑。 */
    public OcrShard claimOcrShard(String attachmentId, int leaseSeconds) {
        List<OcrShard> candidates = jdbc.query("SELECT shard_id,storage_key,page_from,page_to,status,attempt_count FROM legal_material_ocr_shard WHERE attachment_id=? AND (status IN (" + OCR_EXECUTABLE_STATES + ") OR (status='RUNNING' AND lease_until<CURRENT_TIMESTAMP(3))) ORDER BY page_from LIMIT 1",
                (rs,row) -> new OcrShard(rs.getString(1), rs.getString(2), rs.getInt(3), rs.getInt(4), rs.getString(5), rs.getInt(6)), attachmentId);
        if (candidates.isEmpty()) return null;
        OcrShard shard = candidates.get(0);
        int updated = jdbc.update("UPDATE legal_material_ocr_shard SET status='RUNNING',attempt_count=attempt_count+1,lease_until=DATE_ADD(CURRENT_TIMESTAMP(3),INTERVAL ? SECOND) WHERE shard_id=? AND (status IN (" + OCR_EXECUTABLE_STATES + ") OR (status='RUNNING' AND lease_until<CURRENT_TIMESTAMP(3)))", Math.max(30, leaseSeconds), shard.shardId());
        return updated == 1 ? shard : null;
    }

    public void finishOcrShard(String shardId, String error) {
        jdbc.update("UPDATE legal_material_ocr_shard SET status=?,error_message=?,lease_until=NULL WHERE shard_id=?", error == null ? "SUCCEEDED" : "FAILED", error, shardId);
    }

    public void cancelOcrShards(String attachmentId) {
        jdbc.update("UPDATE legal_material_ocr_shard SET status='CANCELLED',lease_until=NULL WHERE attachment_id=? AND status IN ('QUEUED','PENDING','RUNNING')", attachmentId);
    }
    public void resumeOcrShards(String attachmentId) {
        jdbc.update("UPDATE legal_material_ocr_shard SET status='QUEUED',lease_until=NULL,error_message=NULL WHERE attachment_id=? AND status IN ('FAILED','CANCELLED')", attachmentId);
    }
    public Map<String, Object> ocrProgress(String attachmentId) {
        List<Map<String,Object>> rows = jdbc.query("SELECT status,COUNT(*) FROM legal_material_ocr_shard WHERE attachment_id=? GROUP BY status",
                (rs,row) -> Map.<String,Object>of("status",rs.getString(1),"count",rs.getInt(2)), attachmentId);
        return Map.of("attachmentId", attachmentId, "shards", rows);
    }
    public String ocrTerminalStatus(String attachmentId) {
        List<String> statuses = jdbc.query(
                "SELECT status FROM legal_material_ocr_shard WHERE attachment_id=?",
                (rs, row) -> rs.getString(1),
                attachmentId);
        return aggregateOcrTerminalStatus(statuses);
    }

    static String aggregateOcrTerminalStatus(List<String> statuses) {
        if (statuses == null || statuses.isEmpty()) return "RUNNING";
        boolean hasFailure = false;
        for (String status : statuses) {
            String normalized = status == null ? "" : status.toUpperCase(java.util.Locale.ROOT);
            if ("QUEUED".equals(normalized)
                    || "PENDING".equals(normalized)
                    || "RUNNING".equals(normalized)
                    || (!"SUCCEEDED".equals(normalized)
                        && !"FAILED".equals(normalized)
                        && !"CANCELLED".equals(normalized))) {
                return "RUNNING";
            }
            if ("FAILED".equals(normalized) || "CANCELLED".equals(normalized)) {
                hasFailure = true;
            }
        }
        return hasFailure ? "FAILED" : "SUCCEEDED";
    }

    public void upsertOcrSegment(String attachmentId, int pageFrom, int pageTo, String text) {
        String version = "OCR_SHARD_V1";
        String id = UUID.randomUUID().toString().replace("-", "");
        jdbc.update("INSERT INTO legal_material_page_segment(segment_id,attachment_id,material_version,page_from,page_to,segment_no,source_hash,source_text,status,coverage_json) VALUES(?,?,?,?,?,?,?,?, 'SUCCEEDED', CAST(? AS JSON)) ON DUPLICATE KEY UPDATE source_hash=VALUES(source_hash),source_text=VALUES(source_text),status='SUCCEEDED',coverage_json=VALUES(coverage_json)",
                id, attachmentId, version, pageFrom, pageTo, pageFrom, sha256(text), text,
                json(Map.of("ocr", true, "pageFrom", pageFrom, "pageTo", pageTo)));
    }

    public void upsertCoverage(String attachmentId, String materialVersion, int pageTotal, int ocrSuccess,
            int extractedPages, List<Integer> uncoveredPages, Object requiredFacts, String status, String reason) {
        jdbc.update("""
                INSERT INTO legal_material_coverage(attachment_id,material_version,page_total,page_ocr_success,page_extracted,page_uncovered_json,required_fact_json,status,reason)
                VALUES(?,?,?,?,?,CAST(? AS JSON),CAST(? AS JSON),?,?)
                ON DUPLICATE KEY UPDATE page_total=VALUES(page_total),page_ocr_success=VALUES(page_ocr_success),
                    page_extracted=VALUES(page_extracted),page_uncovered_json=VALUES(page_uncovered_json),
                    required_fact_json=VALUES(required_fact_json),status=VALUES(status),reason=VALUES(reason)
                """, attachmentId, materialVersion, pageTotal, ocrSuccess, extractedPages, json(uncoveredPages),
                json(requiredFacts), status, reason);
    }

    private String json(Object value) {
        try { return objectMapper.writeValueAsString(value == null ? java.util.Map.of() : value); }
        catch (Exception e) { throw new IllegalArgumentException("运行时记录序列化失败", e); }
    }

    private Object readJson(String value) {
        try { return value == null ? Map.of() : objectMapper.readValue(value, new TypeReference<Object>() {}); }
        catch (Exception e) { return Map.of("unreadable", true); }
    }
    /**
     * 页段内去重键：类型前缀 + 引文规范化后的 SHA-256。不得把条款原文写入索引列。
     * 已是 {@code TYPE:64hex} 的值原样放行，避免 mapper 与入库各哈希一次。
     */
    static String digestFactKey(String type, String quote) {
        String kind = type == null || type.isBlank() ? "FACT" : type.trim().toUpperCase(java.util.Locale.ROOT);
        String raw = quote == null ? "" : quote.trim();
        String body = raw;
        int colon = raw.indexOf(':');
        if (colon > 0 && raw.substring(0, colon).equalsIgnoreCase(kind)) {
            body = raw.substring(colon + 1);
        }
        if (body.matches("[0-9a-fA-F]{64}")) {
            return kind + ":" + body.toLowerCase(java.util.Locale.ROOT);
        }
        String norm = body.replaceAll("\\s+", "").toLowerCase(java.util.Locale.ROOT);
        return kind + ":" + sha256(norm);
    }

    private static String sha256(String value) {
        try { byte[] digest = MessageDigest.getInstance("SHA-256").digest(value.getBytes(StandardCharsets.UTF_8));
            StringBuilder out = new StringBuilder(64); for (byte b : digest) out.append(String.format("%02x", b)); return out.toString();
        } catch (Exception e) { throw new IllegalStateException("页段哈希失败", e); }
    }

    public record PageSegment(String segmentId, int segmentNo, int pageFrom, int pageTo, String sourceHash,
                              String sourceText, String status, Object coverage) {}
    public record AtomicFact(String factId, String factType, String factKey, Object payload, int pageFrom, int pageTo,
                             String quoteText, BigDecimal confidence, String status) {}
    public record OcrShard(String shardId, String storageKey, int pageFrom, int pageTo, String status, int attempts) {}
    public record OcrQueueItem(String attachmentId, String fileName, int pageTotal) {}
}
