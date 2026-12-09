package com.moonligh.caseanalysis.infra.caseanalysis;

import com.moonligh.caseanalysis.domain.caseanalysis.enums.CaseAnalysisStatusEnum;
import com.moonligh.caseanalysis.domain.caseanalysis.enums.CaseAnalysisStepEnum;
import com.moonligh.caseanalysis.infra.jdbc.JdbcJsonCodec;
import com.moonligh.caseanalysis.service.caseanalysis.quality.CaseAnalysisRepairJobService;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import lombok.extern.log4j.Log4j2;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

/** 案情分析会话 MySQL 仓储；核心状态列可检索，完整业务对象保存为 JSON 快照。 */
@Log4j2
@Repository
@RequiredArgsConstructor
public class CaseAnalysisSessionRepository {

    private final JdbcTemplate jdbc;
    private final JdbcJsonCodec json;

    public String create() {
        String sessionId = UUID.randomUUID().toString().replace("-", "");
        LocalDateTime now = LocalDateTime.now();
        String tenant = firstNonBlank(com.moonligh.caseanalysis.common.core.context.TenantContext.current().tenantId(), "demo-tenant");
        String owner = com.moonligh.caseanalysis.common.core.context.TenantContext.current().userId();
        CaseAnalysisSessionDocument doc = CaseAnalysisSessionDocument.builder()
                .sessionId(sessionId)
                .tenantId(tenant)
                .matterId("matter-" + sessionId)
                .step(CaseAnalysisStepEnum.SYNC.getCode())
                .status(CaseAnalysisStatusEnum.READY.getCode())
                .executionStatus(CaseAnalysisRepairJobService.EXEC_IDLE)
                .resultVersion(0)
                .inputRevision(0L)
                .factRevision(0L)
                .issueRevision(0L)
                .rowVersion(0)
                .createdAt(now)
                .updatedAt(now)
                .build();
        try {
            jdbc.update("""
                    INSERT INTO legal_case_analysis_session
                      (session_id,tenant_id,owner_id,title,step,status,organize_rev,dispute_rev,results_organize_rev,
                       results_dispute_rev,retrieval_run_id,error_message,snapshot_json,row_version,create_dt,update_dt)
                    VALUES (?,?,?,?,?,?,?,?,?,?,?,?,?,0,?,?)
                    """, sessionId, tenant, owner, null, doc.getStep(), doc.getStatus(), null, null, null, null,
                    null, null, json.write(doc), now, now);
        } catch (Exception ex) {
            log.warn("会话表尚未包含 tenant_id/owner_id，回退旧 INSERT：{}", ex.getMessage());
            jdbc.update("""
                    INSERT INTO legal_case_analysis_session
                      (session_id,title,step,status,organize_rev,dispute_rev,results_organize_rev,
                       results_dispute_rev,retrieval_run_id,error_message,snapshot_json,row_version,create_dt,update_dt)
                    VALUES (?,?,?,?,?,?,?,?,?,?,?,0,?,?)
                    """, sessionId, null, doc.getStep(), doc.getStatus(), null, null, null, null,
                    null, null, json.write(doc), now, now);
        }
        log.info("创建案情分析会话(MySQL)，sessionId={}", sessionId);
        return sessionId;
    }

    public Optional<CaseAnalysisSessionDocument> findById(String sessionId) {
        if (sessionId == null || sessionId.isBlank()) return Optional.empty();
        List<CaseAnalysisSessionDocument> rows = jdbc.query(
                "SELECT snapshot_json, row_version FROM legal_case_analysis_session WHERE session_id=?",
                (rs, n) -> {
                    CaseAnalysisSessionDocument doc =
                            json.read(rs.getString("snapshot_json"), CaseAnalysisSessionDocument.class);
                    doc.setRowVersion(rs.getInt("row_version"));
                    return doc;
                },
                sessionId);
        return rows.stream().findFirst();
    }

    /** 不反序列化 snapshot_json，避免 STEP3 大会话把轮询和连接池一起拖死。 */
    public Optional<com.moonligh.caseanalysis.domain.caseanalysis.res.NextStepStatusRes> findNextStepStatus(
            String sessionId) {
        if (sessionId == null || sessionId.isBlank()) {
            return Optional.empty();
        }
        List<com.moonligh.caseanalysis.domain.caseanalysis.res.NextStepStatusRes> rows = jdbc.query(
                """
                SELECT session_id, step, status, error_message,
                       JSON_UNQUOTE(JSON_EXTRACT(snapshot_json, '$.nextStepActionId')) AS action_id,
                       JSON_UNQUOTE(JSON_EXTRACT(snapshot_json, '$.nextStepAction')) AS action_name,
                       JSON_UNQUOTE(JSON_EXTRACT(snapshot_json, '$.nextStepActionStatus')) AS action_status,
                       JSON_UNQUOTE(JSON_EXTRACT(snapshot_json, '$.nextStepRunId')) AS run_id,
                       JSON_UNQUOTE(JSON_EXTRACT(snapshot_json, '$.executionStatus')) AS execution_status,
                       JSON_UNQUOTE(JSON_EXTRACT(snapshot_json, '$.blockedCode')) AS blocked_code
                  FROM legal_case_analysis_session
                 WHERE session_id=?
                """,
                (rs, n) -> {
                    com.moonligh.caseanalysis.domain.caseanalysis.res.NextStepStatusRes res =
                            new com.moonligh.caseanalysis.domain.caseanalysis.res.NextStepStatusRes();
                    res.setSessionId(rs.getString("session_id"));
                    res.setStep(rs.getObject("step") == null ? null : rs.getInt("step"));
                    res.setStatus(rs.getObject("status") == null ? null : rs.getInt("status"));
                    res.setErrorMessage(rs.getString("error_message"));
                    res.setNextStepActionId(nullIfJsonNull(rs.getString("action_id")));
                    res.setNextStepAction(nullIfJsonNull(rs.getString("action_name")));
                    res.setNextStepActionStatus(nullIfJsonNull(rs.getString("action_status")));
                    res.setNextStepRunId(nullIfJsonNull(rs.getString("run_id")));
                    res.setExecutionStatus(nullIfJsonNull(rs.getString("execution_status")));
                    res.setBlockedCode(nullIfJsonNull(rs.getString("blocked_code")));
                    return res;
                },
                sessionId);
        return rows.stream().findFirst();
    }

    public void update(CaseAnalysisSessionDocument doc) {
        updateInternal(doc, null);
    }

    /** 乐观锁更新：expectedVersion 为 null 时不校验版本。 */
    public boolean updateIfVersion(CaseAnalysisSessionDocument doc, Integer expectedVersion) {
        return updateInternal(doc, expectedVersion) > 0;
    }

    private int updateInternal(CaseAnalysisSessionDocument doc, Integer expectedVersion) {
        if (doc == null || doc.getSessionId() == null || doc.getSessionId().isBlank()) {
            throw new IllegalArgumentException("会话文档或 sessionId 不能为空");
        }
        LocalDateTime now = LocalDateTime.now();
        doc.setUpdatedAt(now);
        String where = expectedVersion == null
                ? "WHERE session_id=?"
                : "WHERE session_id=? AND row_version=?";
        Object[] args = expectedVersion == null
                ? new Object[] {
                    doc.getTitle(), doc.getStep(), doc.getStatus(), doc.getOrganizeRev(),
                    doc.getDisputeRev(), doc.getResultsOrganizeRev(), doc.getResultsDisputeRev(),
                    doc.getRetrievalRunId(), doc.getErrorMessage(), json.write(doc), now, doc.getSessionId()
                }
                : new Object[] {
                    doc.getTitle(), doc.getStep(), doc.getStatus(), doc.getOrganizeRev(),
                    doc.getDisputeRev(), doc.getResultsOrganizeRev(), doc.getResultsDisputeRev(),
                    doc.getRetrievalRunId(), doc.getErrorMessage(), json.write(doc), now, doc.getSessionId(),
                    expectedVersion
                };
        int changed = jdbc.update("""
                UPDATE legal_case_analysis_session
                   SET title=?,step=?,status=?,organize_rev=?,dispute_rev=?,results_organize_rev=?,
                       results_dispute_rev=?,retrieval_run_id=?,error_message=?,snapshot_json=?,
                       row_version=row_version+1,update_dt=?
                 """ + where, args);
        if (changed == 0) {
            if (expectedVersion != null) {
                return 0;
            }
            throw new IllegalArgumentException("会话不存在：sessionId=" + doc.getSessionId());
        }
        doc.setRowVersion((doc.getRowVersion() == null ? expectedVersion == null ? 0 : expectedVersion : doc.getRowVersion()) + 1);
        return changed;
    }

    public List<CaseAnalysisSessionDocument> list(int limit) {
        int size = Math.min(Math.max(limit, 1), 100);
        return jdbc.query(
                "SELECT snapshot_json FROM legal_case_analysis_session ORDER BY update_dt DESC LIMIT ?",
                (rs, n) -> json.read(rs.getString("snapshot_json"), CaseAnalysisSessionDocument.class), size);
    }

    public List<CaseAnalysisSessionDocument> listRecoverableAsyncJobs(int limit) {
        int size = Math.min(Math.max(limit, 1), 1000);
        return jdbc.query(
                """
                SELECT snapshot_json, row_version
                  FROM legal_case_analysis_session
                 WHERE JSON_UNQUOTE(JSON_EXTRACT(snapshot_json, '$.asyncJobType'))='RESULTS'
                   AND JSON_UNQUOTE(JSON_EXTRACT(snapshot_json, '$.asyncJobStatus')) IN ('PENDING','CLAIMED')
                 ORDER BY update_dt
                 LIMIT ?
                """,
                (rs, n) -> {
                    CaseAnalysisSessionDocument doc =
                            json.read(rs.getString("snapshot_json"), CaseAnalysisSessionDocument.class);
                    doc.setRowVersion(rs.getInt("row_version"));
                    return doc;
                },
                size);
    }

    /**
     * 历史列表瘦查询：不读取/反序列化 snapshot_json（避免远端大 JSON 拖垮 list）。
     * 仅返回已产生标题的会话（同步完成后会写 title），cause/party 可为 null。
     */
    public List<com.moonligh.caseanalysis.domain.caseanalysis.res.SessionListItem> listItems(int limit) {
        int size = Math.min(Math.max(limit, 1), 100);
        return jdbc.query(
                """
                SELECT session_id, title, step, status, create_dt, update_dt
                  FROM legal_case_analysis_session
                 WHERE title IS NOT NULL AND TRIM(title) <> ''
                 ORDER BY update_dt DESC
                 LIMIT ?
                """,
                (rs, n) -> {
                    com.moonligh.caseanalysis.domain.caseanalysis.res.SessionListItem item =
                            new com.moonligh.caseanalysis.domain.caseanalysis.res.SessionListItem();
                    item.setSessionId(rs.getString("session_id"));
                    item.setTitle(rs.getString("title"));
                    item.setModule("CASE_ANALYSIS");
                    item.setStep(rs.getObject("step") == null ? null : rs.getInt("step"));
                    item.setStatus(rs.getObject("status") == null ? null : rs.getInt("status"));
                    var created = rs.getTimestamp("create_dt");
                    var updated = rs.getTimestamp("update_dt");
                    item.setCreatedAt(created == null ? null : created.toLocalDateTime());
                    item.setUpdatedAt(updated == null ? null : updated.toLocalDateTime());
                    return item;
                },
                size);
    }

    public void delete(String sessionId) {
        if (sessionId == null || sessionId.isBlank()) return;
        jdbc.update("DELETE FROM legal_case_analysis_session WHERE session_id=?", sessionId);
    }

    public boolean deleteIfVersion(String sessionId, int expectedVersion) {
        if (sessionId == null || sessionId.isBlank()) return false;
        return jdbc.update(
                "DELETE FROM legal_case_analysis_session WHERE session_id=? AND row_version=?",
                sessionId, expectedVersion) == 1;
    }

    private static String firstNonBlank(String a, String b) {
        return a == null || a.isBlank() ? b : a;
    }

    private static String nullIfJsonNull(String raw) {
        if (raw == null || raw.isBlank() || "null".equalsIgnoreCase(raw)) {
            return null;
        }
        return raw;
    }
}
