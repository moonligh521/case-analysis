package com.moonligh.caseanalysis.service.caseanalysis;

import java.sql.Timestamp;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import org.springframework.context.annotation.Profile;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

@Component
@Profile("!test")
public class JdbcCaseAnalysisWriteActionStore implements CaseAnalysisWriteActionStore {
    private static final Duration TTL = Duration.ofHours(24);
    private final JdbcTemplate jdbc;

    public JdbcCaseAnalysisWriteActionStore(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public Optional<CaseAnalysisWriteActionRecord> find(String sessionId, String actionId) {
        Instant now = Instant.now();
        jdbc.update("DELETE FROM legal_case_analysis_action WHERE expire_dt<=?", Timestamp.from(now));
        List<CaseAnalysisWriteActionRecord> rows = jdbc.query("""
                SELECT session_id,action_id,revision,action_type,revision_layer,payload_fingerprint,
                       status,response_json,error_code,error_message,create_dt,update_dt,expire_dt
                  FROM legal_case_analysis_action
                 WHERE session_id=? AND action_id=? AND expire_dt>?
                """, (rs, row) -> new CaseAnalysisWriteActionRecord(
                        rs.getString("session_id"), rs.getString("action_id"),
                        rs.getString("action_type"),
                        rs.getString("revision_layer") == null
                                ? null
                                : CaseAnalysisRevisionLayer.valueOf(rs.getString("revision_layer")),
                        rs.getLong("revision"), rs.getString("payload_fingerprint"),
                        rs.getString("status"), rs.getString("response_json"),
                        rs.getString("error_code"), rs.getString("error_message"),
                        rs.getTimestamp("create_dt").toInstant(),
                        rs.getTimestamp("update_dt").toInstant(),
                        rs.getTimestamp("expire_dt").toInstant()),
                sessionId, actionId, Timestamp.from(now));
        return rows.stream().findFirst();
    }

    @Override
    public boolean claim(CaseAnalysisWriteActionRecord record) {
        try {
            return jdbc.update("""
                    INSERT INTO legal_case_analysis_action
                      (session_id,action_id,revision,action,action_type,revision_layer,
                       payload_fingerprint,status,response_json,error_code,error_message,
                       create_dt,update_dt,expire_dt)
                    VALUES (?,?,?,?,?,?,?,?,?,?,?,?,?,?)
                    """,
                    record.sessionId(), record.actionId(), record.expectedRevision(), "STEP1_NEXT",
                    record.actionType(), record.revisionLayer().name(), record.requestFingerprint(),
                    record.status(), nullableJson(record.responseJson()), record.errorCode(),
                    record.errorMessage(), Timestamp.from(record.createdAt()),
                    Timestamp.from(record.updatedAt()), Timestamp.from(record.expiresAt())) == 1;
        } catch (DuplicateKeyException duplicate) {
            return false;
        }
    }

    @Override
    public boolean transition(
            String sessionId, String actionId, String expectedStatus, String nextStatus,
            String responseJson, String errorCode, String errorMessage, Instant updatedAt) {
        return jdbc.update("""
                UPDATE legal_case_analysis_action
                   SET status=?,response_json=?,error_code=?,error_message=?,update_dt=?,expire_dt=?
                 WHERE session_id=? AND action_id=? AND status=?
                """,
                nextStatus, nullableJson(responseJson), errorCode, errorMessage,
                Timestamp.from(updatedAt), Timestamp.from(updatedAt.plus(TTL)),
                sessionId, actionId, expectedStatus) == 1;
    }

    private static String nullableJson(String value) {
        return value == null ? "null" : value;
    }
}
