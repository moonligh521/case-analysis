package com.moonligh.caseanalysis.service.caseanalysis;

import com.moonligh.caseanalysis.domain.caseanalysis.enums.CaseAnalysisNextStepAction;
import com.moonligh.caseanalysis.domain.caseanalysis.model.CaseAnalysisActionRecord;
import com.moonligh.caseanalysis.domain.caseanalysis.res.NextStepRes;
import com.moonligh.caseanalysis.infra.jdbc.JdbcJsonCodec;
import java.sql.Timestamp;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

/** Database-backed action claims shared by every application replica. */
@Component
@org.springframework.context.annotation.Profile("!test")
public class JdbcCaseAnalysisActionIdempotencyStore
        implements CaseAnalysisActionIdempotencyStore {
    private static final Duration TTL = Duration.ofHours(6);

    private final JdbcTemplate jdbc;
    private final JdbcJsonCodec json;
    private final Clock clock;

    @org.springframework.beans.factory.annotation.Autowired
    public JdbcCaseAnalysisActionIdempotencyStore(JdbcTemplate jdbc, JdbcJsonCodec json) {
        this(jdbc, json, Clock.systemUTC());
    }

    JdbcCaseAnalysisActionIdempotencyStore(JdbcTemplate jdbc, JdbcJsonCodec json, Clock clock) {
        this.jdbc = jdbc;
        this.json = json;
        this.clock = clock;
    }

    @Override
    public Optional<CaseAnalysisActionRecord> find(String sessionId, String actionId) {
        cleanupExpired();
        List<CaseAnalysisActionRecord> rows = jdbc.query("""
                SELECT session_id,action_id,revision,action,payload_fingerprint,status,
                       response_json,error_code,error_message,create_dt,update_dt
                  FROM legal_case_analysis_action
                 WHERE session_id=? AND action_id=? AND expire_dt>?
                """, (rs, row) -> new CaseAnalysisActionRecord(
                        rs.getString("session_id"),
                        rs.getLong("revision"),
                        rs.getString("action_id"),
                        CaseAnalysisNextStepAction.valueOf(rs.getString("action")),
                        rs.getString("payload_fingerprint"),
                        rs.getString("status"),
                        json.read(rs.getString("response_json"), NextStepRes.class),
                        rs.getString("error_code"),
                        rs.getString("error_message"),
                        rs.getTimestamp("create_dt").toInstant(),
                        rs.getTimestamp("update_dt").toInstant()),
                sessionId, actionId, Timestamp.from(clock.instant()));
        return rows.stream().findFirst();
    }

    @Override
    public boolean claim(CaseAnalysisActionRecord record) {
        Instant expiresAt = record.updatedAt().plus(TTL);
        try {
            return jdbc.update("""
                    INSERT INTO legal_case_analysis_action
                      (session_id,action_id,revision,action,payload_fingerprint,status,
                       response_json,error_code,error_message,create_dt,update_dt,expire_dt)
                    VALUES (?,?,?,?,?,?,?,?,?,?,?,?)
                    """,
                    record.sessionId(), record.actionId(), record.revision(), record.action().name(),
                    record.payloadFingerprint(), record.status(), json.write(record.response()),
                    record.errorCode(), record.errorMessage(), Timestamp.from(record.createdAt()),
                    Timestamp.from(record.updatedAt()), Timestamp.from(expiresAt)) == 1;
        } catch (DuplicateKeyException duplicate) {
            return false;
        }
    }

    @Override
    public void update(CaseAnalysisActionRecord record) {
        int changed = jdbc.update("""
                UPDATE legal_case_analysis_action
                   SET status=?,response_json=?,error_code=?,error_message=?,update_dt=?,expire_dt=?
                 WHERE session_id=? AND action_id=? AND payload_fingerprint=?
                """,
                record.status(), json.write(record.response()), record.errorCode(), record.errorMessage(),
                Timestamp.from(record.updatedAt()), Timestamp.from(record.updatedAt().plus(TTL)),
                record.sessionId(), record.actionId(), record.payloadFingerprint());
        if (changed != 1) {
            throw new IllegalStateException("idempotency action update lost claim");
        }
    }

    private void cleanupExpired() {
        jdbc.update(
                "DELETE FROM legal_case_analysis_action WHERE expire_dt<=?",
                Timestamp.from(clock.instant()));
    }
}
