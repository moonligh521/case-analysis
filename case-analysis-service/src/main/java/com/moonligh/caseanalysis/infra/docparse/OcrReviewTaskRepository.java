package com.moonligh.caseanalysis.infra.docparse;

import com.moonligh.caseanalysis.infra.jdbc.JdbcJsonCodec;
import java.time.LocalDateTime;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

@Repository
@RequiredArgsConstructor
public class OcrReviewTaskRepository {
    private final JdbcTemplate jdbc;
    private final JdbcJsonCodec json;

    public void upsert(OcrReviewTask task) {
        jdbc.update("""
                INSERT INTO legal_ocr_review_task(task_id,attachment_id,page_no,field_id,block_id,field_type,reason,priority,status,
                  source_text,suggested_value,bbox_json,evidence_json,create_dt,update_dt)
                VALUES(?,?,?,?,?,?,?,?,?,?,?,?,?,?,?) ON DUPLICATE KEY UPDATE reason=VALUES(reason),
                  priority=VALUES(priority),source_text=VALUES(source_text),suggested_value=VALUES(suggested_value),
                  bbox_json=VALUES(bbox_json),evidence_json=VALUES(evidence_json),update_dt=VALUES(update_dt)
                """, task.getTaskId(), task.getAttachmentId(), task.getPageNo(),
                task.getFieldId(), task.getBlockId(), task.getFieldType() == null ? null : task.getFieldType().name(), task.getReason(), task.getPriority(),
                task.getStatus().name(), task.getSourceText(), task.getSuggestedValue(), json.write(task.getBbox()),
                null,
                task.getCreatedAt(), task.getCreatedAt());
    }

    public List<OcrReviewTask> list(String attachmentId) {
        return jdbc.query("SELECT * FROM legal_ocr_review_task WHERE attachment_id=? ORDER BY page_no,create_dt",
                (rs,n) -> OcrReviewTask.builder().taskId(rs.getString("task_id"))
                        .attachmentId(rs.getString("attachment_id")).pageNo(rs.getInt("page_no"))
                        .fieldId(rs.getString("field_id")).blockId(rs.getString("block_id"))
                        .fieldType(rs.getString("field_type") == null ? null : LegalFieldType.valueOf(rs.getString("field_type")))
                        .reason(rs.getString("reason")).priority(rs.getString("priority"))
                        .status(OcrReviewStatus.valueOf(rs.getString("status"))).sourceText(rs.getString("source_text"))
                        .suggestedValue(rs.getString("suggested_value")).confirmedValue(rs.getString("confirmed_value"))
                        .bbox(json.read(rs.getString("bbox_json"), BoundingBox.class)).reviewerId(rs.getString("reviewer_id"))
                        .reviewedAt(toLocal(rs.getTimestamp("reviewed_at"))).createdAt(toLocal(rs.getTimestamp("create_dt"))).build(),
                attachmentId);
    }

    public boolean exists(String attachmentId) {
        Integer n=jdbc.queryForObject("SELECT COUNT(*) FROM legal_ocr_review_task WHERE attachment_id=?",Integer.class,attachmentId);
        return n != null && n > 0;
    }

    public void decide(String taskId, OcrReviewStatus status, String value, String reviewerId) {
        int n=jdbc.update("UPDATE legal_ocr_review_task SET status=?,confirmed_value=?,reviewer_id=?,reviewed_at=NOW(3),update_dt=NOW(3) WHERE task_id=?",
                status.name(), value, reviewerId, taskId);
        if(n==0) throw new IllegalArgumentException("复核任务不存在："+taskId);
    }
    private static LocalDateTime toLocal(java.sql.Timestamp t){return t==null?null:t.toLocalDateTime();}
}
