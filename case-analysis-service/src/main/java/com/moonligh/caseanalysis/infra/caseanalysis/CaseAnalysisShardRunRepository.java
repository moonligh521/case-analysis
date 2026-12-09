package com.moonligh.caseanalysis.infra.caseanalysis;

import com.fasterxml.jackson.databind.ObjectMapper;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

/**
 * P03 map/reduce 分片持久化。表 legal_case_analysis_shard_run，不属于 P01 材料库。
 */
@Repository
@RequiredArgsConstructor
public class CaseAnalysisShardRunRepository {

    private final JdbcTemplate jdbc;
    private final ObjectMapper objectMapper;

    public String ensureShard(String sessionId, String runType, String idempotencyKey, int shardNo, int shardTotal,
            Object inputRefs) {
        String id = UUID.randomUUID().toString().replace("-", "");
        jdbc.update("""
                INSERT INTO legal_case_analysis_shard_run(shard_run_id,session_id,run_type,idempotency_key,shard_no,shard_total,input_ref_json,status)
                VALUES(?,?,?,?,?,?,CAST(? AS JSON),'QUEUED')
                ON DUPLICATE KEY UPDATE shard_total=VALUES(shard_total),input_ref_json=VALUES(input_ref_json),update_dt=CURRENT_TIMESTAMP(3)
                """, id, sessionId, runType, idempotencyKey, shardNo, shardTotal, json(inputRefs));
        List<String> ids = jdbc.query(
                "SELECT shard_run_id FROM legal_case_analysis_shard_run WHERE session_id=? AND run_type=? AND idempotency_key=? AND shard_no=?",
                (rs, row) -> rs.getString(1), sessionId, runType, idempotencyKey, shardNo);
        return ids.isEmpty() ? id : ids.get(0);
    }

    public boolean claimShard(String shardRunId, int leaseSeconds) {
        int affected = jdbc.update("""
                UPDATE legal_case_analysis_shard_run
                SET status='RUNNING',attempt_count=attempt_count+1,lease_until=DATE_ADD(CURRENT_TIMESTAMP(3), INTERVAL ? SECOND)
                WHERE shard_run_id=? AND (status='QUEUED' OR (status='RUNNING' AND lease_until<CURRENT_TIMESTAMP(3)))
                """, Math.max(30, leaseSeconds), shardRunId);
        return affected == 1;
    }

    public void succeedShard(String shardRunId, Object output, Object cost) {
        jdbc.update(
                "UPDATE legal_case_analysis_shard_run SET status='SUCCEEDED',output_json=?,cost_json=CAST(? AS JSON),lease_until=NULL WHERE shard_run_id=?",
                json(output), json(cost), shardRunId);
    }

    public void failShard(String shardRunId, String code, String message, Object cost) {
        jdbc.update(
                "UPDATE legal_case_analysis_shard_run SET status='FAILED',error_code=?,error_message=?,cost_json=CAST(? AS JSON),lease_until=NULL WHERE shard_run_id=?",
                code, message, json(cost), shardRunId);
    }

    public String findSucceededShardOutput(String shardRunId) {
        List<String> rows = jdbc.query(
                "SELECT output_json FROM legal_case_analysis_shard_run WHERE shard_run_id=? AND status='SUCCEEDED'",
                (rs, row) -> rs.getString(1), shardRunId);
        if (rows.isEmpty() || rows.get(0) == null) {
            return null;
        }
        try {
            Object decoded = objectMapper.readValue(rows.get(0), Object.class);
            return decoded instanceof String value ? value : objectMapper.writeValueAsString(decoded);
        } catch (Exception ignored) {
            return rows.get(0);
        }
    }

    private String json(Object value) {
        try {
            return objectMapper.writeValueAsString(value == null ? Map.of() : value);
        } catch (Exception e) {
            throw new IllegalArgumentException("分片记录序列化失败", e);
        }
    }
}
