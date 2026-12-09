package com.moonligh.caseanalysis.infra.docparse;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.moonligh.caseanalysis.domain.document.enums.AttachmentExtractStatusEnum;
import com.moonligh.caseanalysis.infra.jdbc.JdbcJsonCodec;
import com.moonligh.caseanalysis.infra.ocr.OcrProperties;
import com.moonligh.caseanalysis.service.attachment.AttachmentRecord;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import lombok.RequiredArgsConstructor;
import lombok.extern.log4j.Log4j2;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

/** 附件元数据与轻量材料资产的 MySQL 存储。 */
@Log4j2
@Service
@RequiredArgsConstructor
public class AttachmentMetaStore {

    private final OcrProperties ocrProperties;
    private final JdbcTemplate jdbc;
    private final JdbcJsonCodec json;
    private final ObjectMapper objectMapper;

    public void save(AttachmentRecord r) {
        if (r == null || !StringUtils.hasText(r.getAttachmentId())) return;
        Instant now = Instant.now();
        if (ocrProperties.isAttachmentMetaStoreEnabled()) {
            jdbc.update("""
                    INSERT INTO legal_material_attachment
                      (attachment_id,file_name,content_type,storage_key,content_hash,extract_status,polished_text,
                       message,organized_text,fact_pack_json,organize_status,organize_mode,organize_chunk_count,digest_strategy,
                       digest_priority_page_count,digest_index_page_count,recognize_done_pages,recognize_total_pages,
                       page_preview_json,organize_input_hash,organize_version,material_card_cache_hit,row_version,update_dt)
                    VALUES (?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,0,?)
                    ON DUPLICATE KEY UPDATE file_name=VALUES(file_name),content_type=VALUES(content_type),
                      storage_key=VALUES(storage_key),content_hash=VALUES(content_hash),extract_status=VALUES(extract_status),
                      polished_text=VALUES(polished_text),message=VALUES(message),organized_text=VALUES(organized_text),
                      fact_pack_json=VALUES(fact_pack_json),
                      organize_status=VALUES(organize_status),organize_mode=VALUES(organize_mode),
                      organize_chunk_count=VALUES(organize_chunk_count),digest_strategy=VALUES(digest_strategy),
                      digest_priority_page_count=VALUES(digest_priority_page_count),
                      digest_index_page_count=VALUES(digest_index_page_count),recognize_done_pages=VALUES(recognize_done_pages),
                      recognize_total_pages=VALUES(recognize_total_pages),page_preview_json=VALUES(page_preview_json),
                      organize_input_hash=VALUES(organize_input_hash),organize_version=VALUES(organize_version),
                      material_card_cache_hit=VALUES(material_card_cache_hit),
                      row_version=row_version+1,update_dt=VALUES(update_dt)
                    """, r.getAttachmentId(), r.getFileName(), r.getContentType(), r.getStorageKey(), r.getContentHash(),
                    r.getExtractStatus() == null ? null : r.getExtractStatus().name(), r.getPolishedText(), r.getMessage(),
                    r.getOrganizedText(), r.getFactPackJson(), r.getOrganizeStatus(), r.getOrganizeMode(), r.getOrganizeChunkCount(),
                    r.getDigestStrategy(), r.getDigestPriorityPageCount(), r.getDigestIndexPageCount(),
                    r.getRecognizeDonePages(), r.getRecognizeTotalPages(), json.write(r.getPagePreviewUrls()),
                    r.getOrganizeInputHash(), r.getOrganizeVersion(), r.getMaterialCardCacheHit(), Timestamp.from(now));
        }
        if (ocrProperties.isMaterialAssetEnabled() && StringUtils.hasText(r.getContentHash())) {
            String hash = r.getContentHash().trim().toLowerCase();
            String sourceFormat = r.getRecognition() == null ? null : r.getRecognition().getSourceFormat();
            jdbc.update("""
                    INSERT INTO legal_material(material_id,content_hash,file_name,source_format,latest_attachment_id,update_dt)
                    VALUES(?,?,?,?,?,?) ON DUPLICATE KEY UPDATE file_name=VALUES(file_name),
                    source_format=COALESCE(VALUES(source_format),source_format),
                    latest_attachment_id=VALUES(latest_attachment_id),update_dt=VALUES(update_dt)
                    """, hash, hash, r.getFileName(), sourceFormat, r.getAttachmentId(), Timestamp.from(now));
        }
    }

    public Optional<AttachmentRecord> findMeta(String attachmentId) {
        if (!ocrProperties.isAttachmentMetaStoreEnabled() || !StringUtils.hasText(attachmentId)) return Optional.empty();
        List<AttachmentRecord> rows = jdbc.query("SELECT * FROM legal_material_attachment WHERE attachment_id=?", (rs, n) -> {
            Map<Integer, String> previews = null;
            String raw = rs.getString("page_preview_json");
            if (StringUtils.hasText(raw)) {
                try { previews = objectMapper.readValue(raw, new TypeReference<>() {}); }
                catch (Exception e) { log.warn("页预览 JSON 读取失败 attachmentId={}", attachmentId); }
            }
            String status = rs.getString("extract_status");
            return AttachmentRecord.builder()
                    .attachmentId(rs.getString("attachment_id")).fileName(rs.getString("file_name"))
                    .contentType(rs.getString("content_type")).storageKey(rs.getString("storage_key"))
                    .contentHash(rs.getString("content_hash"))
                    .extractStatus(status == null ? null : AttachmentExtractStatusEnum.valueOf(status))
                    .polishedText(rs.getString("polished_text")).message(rs.getString("message"))
                    .organizedText(rs.getString("organized_text")).factPackJson(rs.getString("fact_pack_json"))
                    .organizeStatus(rs.getString("organize_status"))
                    .organizeMode(rs.getString("organize_mode")).organizeChunkCount((Integer) rs.getObject("organize_chunk_count"))
                    .digestStrategy(rs.getString("digest_strategy"))
                    .digestPriorityPageCount((Integer) rs.getObject("digest_priority_page_count"))
                    .digestIndexPageCount((Integer) rs.getObject("digest_index_page_count"))
                    .recognizeDonePages((Integer) rs.getObject("recognize_done_pages"))
                    .recognizeTotalPages((Integer) rs.getObject("recognize_total_pages"))
                    .organizeInputHash(rs.getString("organize_input_hash"))
                    .organizeVersion(rs.getString("organize_version"))
                    .materialCardCacheHit((Boolean) rs.getObject("material_card_cache_hit"))
                    .pagePreviewUrls(previews).recognition(null).build();
        }, attachmentId.trim());
        return rows.stream().findFirst();
    }

    /**
     * OCR aggregate projection with terminal-state CAS. A stale runner may refresh PENDING but
     * cannot downgrade a terminal OK/FAILED row written by another instance.
     */
    public int updateOcrStatus(
            String attachmentId,
            AttachmentExtractStatusEnum status,
            String message,
            Integer donePages,
            Integer totalPages) {
        if (!ocrProperties.isAttachmentMetaStoreEnabled()
                || !StringUtils.hasText(attachmentId)
                || status == null) {
            return 0;
        }
        return jdbc.update("""
                UPDATE legal_material_attachment
                SET extract_status=?,message=?,
                    recognize_done_pages=COALESCE(?,recognize_done_pages),
                    recognize_total_pages=COALESCE(?,recognize_total_pages),
                    row_version=row_version+1,update_dt=?
                WHERE attachment_id=?
                  AND (extract_status IS NULL OR extract_status='OCR_PENDING')
                """, status.name(), message, donePages, totalPages, Timestamp.from(Instant.now()),
                attachmentId.trim());
    }

    /** Explicit user retry is the only path allowed to reopen a terminal OCR attachment. */
    public int resetOcrPending(String attachmentId, String message) {
        if (!ocrProperties.isAttachmentMetaStoreEnabled() || !StringUtils.hasText(attachmentId)) {
            return 0;
        }
        return jdbc.update("""
                UPDATE legal_material_attachment
                SET extract_status='OCR_PENDING',message=?,row_version=row_version+1,update_dt=?
                WHERE attachment_id=?
                """, message, Timestamp.from(Instant.now()), attachmentId.trim());
    }

    public Optional<MaterialDocument> findMaterial(String contentHash) {
        if (!ocrProperties.isMaterialAssetEnabled() || !StringUtils.hasText(contentHash)) return Optional.empty();
        List<MaterialDocument> rows = jdbc.query("SELECT * FROM legal_material WHERE material_id=?", (rs, n) ->
                MaterialDocument.builder().materialId(rs.getString("material_id")).contentHash(rs.getString("content_hash"))
                        .fileName(rs.getString("file_name")).sourceFormat(rs.getString("source_format"))
                        .latestAttachmentId(rs.getString("latest_attachment_id"))
                        .updatedAt(rs.getTimestamp("update_dt").toInstant()).build(), contentHash.trim().toLowerCase());
        return rows.stream().findFirst();
    }
}
