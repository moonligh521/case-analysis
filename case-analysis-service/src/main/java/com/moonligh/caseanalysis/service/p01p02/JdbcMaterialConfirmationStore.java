package com.moonligh.caseanalysis.service.p01p02;

import com.fasterxml.jackson.core.type.TypeReference;
import com.moonligh.caseanalysis.infra.docparse.BoundingBox;
import com.moonligh.caseanalysis.infra.docparse.LegalFieldType;
import com.moonligh.caseanalysis.infra.jdbc.JdbcJsonCodec;
import java.math.BigDecimal;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

@Slf4j
@Component
@RequiredArgsConstructor
public class JdbcMaterialConfirmationStore implements MaterialConfirmationStore {

    private static final TypeReference<List<String>> STRING_LIST = new TypeReference<>() {};

    private final JdbcTemplate jdbc;
    private final JdbcJsonCodec json;

    @Override
    public void saveCandidates(String attachmentId, List<MaterialFieldCandidate> candidates) {
        if (!StringUtils.hasText(attachmentId)) {
            return;
        }
        jdbc.update("DELETE FROM legal_material_field_candidate WHERE attachment_id=?", attachmentId);
        if (candidates == null) {
            return;
        }
        for (MaterialFieldCandidate c : candidates) {
            if (c == null || !StringUtils.hasText(c.getCandidateId())) {
                continue;
            }
            jdbc.update(
                    """
                    INSERT INTO legal_material_field_candidate(
                      candidate_id, case_id, attachment_id, file_name, page_no, block_id, field_type,
                      raw_value, normalized_value, ai_original_value, confidence, candidate_status,
                      quote, bbox_json, risk_tags_json, version, review_priority, absence_reason)
                    VALUES (?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?)
                    """,
                    c.getCandidateId(),
                    c.getCaseId(),
                    attachmentId,
                    c.getFileName(),
                    c.getPageNo(),
                    c.getBlockId(),
                    c.getFieldType() == null ? LegalFieldType.SEAL_TEXT.name() : c.getFieldType().name(),
                    c.getRawValue(),
                    c.getNormalizedValue(),
                    c.getAiOriginalValue(),
                    c.getConfidence(),
                    c.getCandidateStatus() == null
                            ? FieldCandidateStatus.CANDIDATE.name()
                            : c.getCandidateStatus().name(),
                    c.getQuote(),
                    json.write(c.getBbox()),
                    json.write(c.getRiskTags() == null ? List.of() : c.getRiskTags()),
                    c.getVersion(),
                    c.getReviewPriority(),
                    c.getAbsenceReason() == null ? null : c.getAbsenceReason().name());
        }
    }

    @Override
    public List<MaterialFieldCandidate> loadCandidates(String attachmentId) {
        if (!StringUtils.hasText(attachmentId)) {
            return List.of();
        }
        return jdbc.query(
                """
                SELECT candidate_id, case_id, attachment_id, file_name, page_no, block_id, field_type,
                       raw_value, normalized_value, ai_original_value, confidence, candidate_status,
                       quote, bbox_json, risk_tags_json, version, review_priority, absence_reason
                FROM legal_material_field_candidate
                WHERE attachment_id=?
                ORDER BY page_no, field_type, candidate_id
                """,
                this::mapCandidate,
                attachmentId);
    }

    @Override
    public void savePageQualities(String attachmentId, List<MaterialPageQuality> qualities) {
        if (!StringUtils.hasText(attachmentId)) {
            return;
        }
        if (qualities == null) {
            return;
        }
        for (MaterialPageQuality q : qualities) {
            if (q == null) {
                continue;
            }
            // UPSERT：并发 status/ingest 同时写同一页时不会撞 PRIMARY。
            jdbc.update(
                    """
                    INSERT INTO legal_material_page_quality(
                      attachment_id, page_no, usability, readability_score, ocr_confidence,
                      quality_flags_json, text_block_count, review_priority, source_hash)
                    VALUES (?,?,?,?,?,?,?,?,?)
                    ON DUPLICATE KEY UPDATE
                      usability=VALUES(usability),
                      readability_score=VALUES(readability_score),
                      ocr_confidence=VALUES(ocr_confidence),
                      quality_flags_json=VALUES(quality_flags_json),
                      text_block_count=VALUES(text_block_count),
                      review_priority=VALUES(review_priority),
                      source_hash=VALUES(source_hash)
                    """,
                    attachmentId,
                    q.pageNo(),
                    q.usability() == null ? PageUsability.READABLE.name() : q.usability().name(),
                    q.readabilityScore(),
                    q.ocrConfidence(),
                    json.write(q.qualityFlags()),
                    q.textBlockCount(),
                    q.reviewPriority(),
                    q.sourceHash());
        }
    }

    @Override
    public List<MaterialPageQuality> loadPageQualities(String attachmentId) {
        if (!StringUtils.hasText(attachmentId)) {
            return List.of();
        }
        return jdbc.query(
                """
                SELECT attachment_id, page_no, usability, readability_score, ocr_confidence,
                       quality_flags_json, text_block_count, review_priority, source_hash
                FROM legal_material_page_quality
                WHERE attachment_id=?
                ORDER BY page_no
                """,
                this::mapQuality,
                attachmentId);
    }

    @Override
    public void appendAudit(MaterialConfirmationAudit audit) {
        if (audit == null || !StringUtils.hasText(audit.attachmentId())) {
            return;
        }
        jdbc.update(
                """
                INSERT INTO legal_material_confirmation_audit(
                  audit_id, attachment_id, material_version, candidate_id, operator_id,
                  action, original_value, corrected_value, reason, version, operated_at)
                VALUES (?,?,?,?,?,?,?,?,?,?,?)
                """,
                audit.auditId(),
                audit.attachmentId(),
                audit.materialVersion(),
                audit.candidateId(),
                audit.operatorId(),
                audit.action(),
                audit.originalValue(),
                audit.correctedValue(),
                audit.reason(),
                audit.version(),
                Timestamp.from(audit.operatedAt() == null ? Instant.now() : audit.operatedAt()));
    }

    @Override
    public List<MaterialConfirmationAudit> loadAudits(String attachmentId) {
        if (!StringUtils.hasText(attachmentId)) {
            return List.of();
        }
        return jdbc.query(
                """
                SELECT audit_id, attachment_id, material_version, candidate_id, operator_id,
                       action, original_value, corrected_value, reason, version, operated_at
                FROM legal_material_confirmation_audit
                WHERE attachment_id=?
                ORDER BY operated_at, audit_id
                """,
                this::mapAudit,
                attachmentId);
    }

    private MaterialFieldCandidate mapCandidate(ResultSet rs, int rowNum) throws SQLException {
        MaterialFieldCandidate c = new MaterialFieldCandidate();
        c.setCandidateId(rs.getString("candidate_id"));
        c.setCaseId(rs.getString("case_id"));
        c.setAttachmentId(rs.getString("attachment_id"));
        c.setFileName(rs.getString("file_name"));
        c.setPageNo(rs.getInt("page_no"));
        c.setBlockId(rs.getString("block_id"));
        c.setFieldType(enumOr(LegalFieldType.class, rs.getString("field_type"), LegalFieldType.SEAL_TEXT));
        c.setRawValue(rs.getString("raw_value"));
        c.setNormalizedValue(rs.getString("normalized_value"));
        c.setAiOriginalValue(rs.getString("ai_original_value"));
        BigDecimal confidence = rs.getBigDecimal("confidence");
        c.setConfidence(confidence == null ? null : confidence.doubleValue());
        c.setCandidateStatus(enumOr(FieldCandidateStatus.class, rs.getString("candidate_status"),
                FieldCandidateStatus.CANDIDATE));
        c.setQuote(rs.getString("quote"));
        c.setBbox(json.read(rs.getString("bbox_json"), BoundingBox.class));
        List<String> tags = json.read(rs.getString("risk_tags_json"), STRING_LIST);
        c.setRiskTags(tags == null ? new ArrayList<>() : new ArrayList<>(tags));
        c.setVersion(rs.getInt("version"));
        c.setReviewPriority(rs.getString("review_priority"));
        String absence = rs.getString("absence_reason");
        c.setAbsenceReason(absence == null || absence.isBlank()
                ? null
                : enumOr(FieldAbsenceReason.class, absence, null));
        return c;
    }

    private MaterialPageQuality mapQuality(ResultSet rs, int rowNum) throws SQLException {
        List<String> flags = json.read(rs.getString("quality_flags_json"), STRING_LIST);
        BigDecimal readability = rs.getBigDecimal("readability_score");
        BigDecimal ocr = rs.getBigDecimal("ocr_confidence");
        return MaterialPageQuality.of(
                rs.getString("attachment_id"),
                rs.getInt("page_no"),
                enumOr(PageUsability.class, rs.getString("usability"), PageUsability.READABLE),
                readability == null ? 0 : readability.doubleValue(),
                ocr == null ? null : ocr.doubleValue(),
                flags == null ? List.of() : flags,
                rs.getInt("text_block_count"),
                rs.getString("review_priority"),
                rs.getString("source_hash"));
    }

    private MaterialConfirmationAudit mapAudit(ResultSet rs, int rowNum) throws SQLException {
        Timestamp operated = rs.getTimestamp("operated_at");
        return new MaterialConfirmationAudit(
                rs.getString("audit_id"),
                rs.getString("attachment_id"),
                rs.getString("material_version"),
                rs.getString("candidate_id"),
                rs.getString("operator_id"),
                operated == null ? Instant.now() : operated.toInstant(),
                rs.getString("action"),
                rs.getString("original_value"),
                rs.getString("corrected_value"),
                rs.getString("reason"),
                rs.getInt("version"));
    }

    private static <E extends Enum<E>> E enumOr(Class<E> type, String raw, E fallback) {
        if (raw == null || raw.isBlank()) {
            return fallback;
        }
        try {
            return Enum.valueOf(type, raw.trim());
        } catch (IllegalArgumentException ex) {
            log.warn("未知枚举 {} 值 {}，回退 {}", type.getSimpleName(), raw, fallback);
            return fallback;
        }
    }
}
