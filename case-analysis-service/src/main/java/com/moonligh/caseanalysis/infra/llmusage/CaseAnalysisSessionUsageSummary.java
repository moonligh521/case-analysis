package com.moonligh.caseanalysis.infra.llmusage;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.moonligh.caseanalysis.domain.llmusage.enums.LlmCallStageEnum;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import lombok.RequiredArgsConstructor;
import lombok.extern.log4j.Log4j2;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

@Log4j2
@Component
@RequiredArgsConstructor
public class CaseAnalysisSessionUsageSummary {

    private static final String BIZ_TYPE_CASE_ANALYSIS = "案情分析";
    private static final String BIZ_TYPE_DOCUMENT_DRAFT = "文书生成";

    private static String upsertSql(String bizType) {
        return """
            INSERT INTO legal_llm_token_usage_session
            (session_id, biz_type, call_count, prompt_tokens, completion_tokens, total_tokens,
             stage_breakdown_json, material_attachment_count, material_call_count,
             material_total_tokens, material_missing_count, regen_count, finalized)
            VALUES (?, '%s', ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, 0)
            ON DUPLICATE KEY UPDATE
              call_count = VALUES(call_count),
              prompt_tokens = VALUES(prompt_tokens),
              completion_tokens = VALUES(completion_tokens),
              total_tokens = VALUES(total_tokens),
              stage_breakdown_json = VALUES(stage_breakdown_json),
              material_attachment_count = VALUES(material_attachment_count),
              material_call_count = VALUES(material_call_count),
              material_total_tokens = VALUES(material_total_tokens),
              material_missing_count = VALUES(material_missing_count),
              regen_count = regen_count + VALUES(regen_count)
            """.formatted(bizType);
    }

    private static final String FINALIZE_SQL =
            "UPDATE legal_llm_token_usage_session SET finalized=1 WHERE session_id=?";

    private static final String SEED_SQL =
            "SELECT call_count, prompt_tokens, completion_tokens, total_tokens, stage_breakdown_json "
                    + "FROM legal_llm_token_usage_session WHERE session_id=?";

    private final JdbcTemplate jdbcTemplate;
    private final LlmUsageSessionAccumulator accumulator;
    private final AsyncJdbcLlmUsageRecorder recorder;
    private final ObjectMapper objectMapper;

    /**
     * 进程重启后内存账本为空：从汇总表回填，避免后续 refresh 用 0 覆盖已落库行。
     * 该 session 已在账本中则 no-op。JDBC/解析失败只 warn，不抛出。
     */
    public void seedFromDb(String sessionId) {
        if (!StringUtils.hasText(sessionId)) {
            return;
        }
        String sid = sessionId.trim();
        if (accumulator.snapshot(sid) != null) {
            return;
        }
        try {
            List<Map<String, Object>> rows = jdbcTemplate.queryForList(SEED_SQL, new Object[]{sid});
            if (rows == null || rows.isEmpty()) {
                return;
            }
            Map<String, Object> row = rows.get(0);
            Map<Integer, LlmUsageSessionAccumulator.StageAgg> breakdown;
            try {
                breakdown = parseBreakdown(row.get("stage_breakdown_json"));
            } catch (Exception e) {
                log.warn("会话 token 账本 breakdown 解析失败 sessionId={}：{}", sid, e.getMessage(), e);
                breakdown = new LinkedHashMap<>();
            }
            accumulator.seedIfAbsent(sid, new LlmUsageSessionAccumulator.Snapshot(
                    toInt(row.get("call_count")),
                    toInt(row.get("prompt_tokens")),
                    toInt(row.get("completion_tokens")),
                    toInt(row.get("total_tokens")),
                    breakdown));
        } catch (Throwable e) {
            log.warn("会话 token 账本从库回填失败 sessionId={}：{}", sid, e.getMessage(), e);
        }
    }

    public void refresh(String sessionId, List<String> attachmentIds, boolean regen) {
        if (!StringUtils.hasText(sessionId)) {
            return;
        }
        try {
            LlmUsageSessionAccumulator.Snapshot snap = accumulator.snapshot(sessionId.trim());
            int calls = snap == null ? 0 : snap.callCount();
            int prompt = snap == null ? 0 : snap.promptTokens();
            int completion = snap == null ? 0 : snap.completionTokens();
            int total = snap == null ? 0 : snap.totalTokens();
            String breakdown = writeBreakdown(snap);

            MaterialAgg material = queryMaterial(attachmentIds);
            backfillMaterialSessionId(sessionId.trim(), attachmentIds);
            Object[] args = {
                    sessionId.trim(),
                    calls,
                    prompt,
                    completion,
                    total,
                    breakdown,
                    material.attachmentCount,
                    material.callCount,
                    material.totalTokens,
                    material.missingCount,
                    regen ? 1 : 0
            };
            jdbcTemplate.update(upsertSql(BIZ_TYPE_CASE_ANALYSIS), args);
        } catch (Throwable e) {
            log.warn("会话 token 汇总刷新失败 sessionId={}：{}", sessionId, e.getMessage(), e);
        }
    }

    /**
     * 文书起草结束后写入汇总：{@code biz_type=文书生成}，材料字段恒为 0，并冻结。
     */
    public void finalizeDocumentDraft(String sessionId) {
        if (!StringUtils.hasText(sessionId)) {
            return;
        }
        String sid = sessionId.trim();
        try {
            LlmUsageSessionAccumulator.Snapshot snap = accumulator.snapshot(sid);
            int calls = snap == null ? 0 : snap.callCount();
            int prompt = snap == null ? 0 : snap.promptTokens();
            int completion = snap == null ? 0 : snap.completionTokens();
            int total = snap == null ? 0 : snap.totalTokens();
            String breakdown = writeBreakdown(snap);
            Object[] args = {
                    sid,
                    calls,
                    prompt,
                    completion,
                    total,
                    breakdown,
                    0,
                    0,
                    0,
                    0,
                    0
            };
            jdbcTemplate.update(upsertSql(BIZ_TYPE_DOCUMENT_DRAFT), args);
            jdbcTemplate.update(FINALIZE_SQL, sid);
        } catch (Throwable e) {
            log.warn("文书生成 token 汇总冻结失败 sessionId={}：{}", sid, e.getMessage(), e);
        }
    }

    public void finalizeAndLog(String sessionId, List<String> attachmentIds, boolean regen) {
        refresh(sessionId, attachmentIds, regen);
        try {
            jdbcTemplate.update(FINALIZE_SQL, sessionId);
        } catch (Throwable e) {
            log.warn("会话 token 汇总冻结失败 sessionId={}：{}", sessionId, e.getMessage(), e);
        }
        try {
            logSummary(sessionId, attachmentIds);
        } catch (Throwable e) {
            log.warn("会话 token 汇总日志失败 sessionId={}：{}", sessionId, e.getMessage(), e);
        }
    }

    private MaterialAgg queryMaterial(List<String> attachmentIds) {
        List<String> ids = normalizeIds(attachmentIds);
        if (ids.isEmpty()) {
            return new MaterialAgg(0, 0, 0, 0, false);
        }
        try {
            try {
                recorder.flushPending();
            } catch (Throwable e) {
                log.warn("材料反查前 flush 失败：{}", e.getMessage());
            }
            String placeholders = String.join(",", java.util.Collections.nCopies(ids.size(), "?"));
            String sql = "SELECT attachment_id AS attachment_id, COUNT(*) AS calls, "
                    + "COALESCE(SUM(total_tokens),0) AS tokens FROM legal_llm_token_usage "
                    + "WHERE attachment_id IN (" + placeholders + ") AND stage_code BETWEEN 101 AND 103 "
                    + "GROUP BY attachment_id";
            List<Map<String, Object>> rows = jdbcTemplate.queryForList(sql, ids.toArray());
            java.util.HashSet<String> hit = new java.util.HashSet<>();
            int callCount = 0;
            int tokens = 0;
            for (Map<String, Object> row : rows) {
                Object aid = row.get("attachment_id");
                if (aid != null) {
                    hit.add(String.valueOf(aid));
                }
                callCount += ((Number) row.get("calls")).intValue();
                tokens += ((Number) row.get("tokens")).intValue();
            }
            int missing = 0;
            for (String id : ids) {
                if (!hit.contains(id)) {
                    missing++;
                }
            }
            return new MaterialAgg(ids.size(), callCount, tokens, missing, false);
        } catch (Throwable e) {
            log.warn("材料 token 反查失败，按全部缺失处理 attachmentCount={}：{}",
                    ids.size(), e.getMessage(), e);
            return new MaterialAgg(ids.size(), 0, 0, ids.size(), true);
        }
    }

    /**
     * OCR/整理写入时常只有 attachment_id、session_id 为空。
     * 管理端材料表按 session_id + 101–103 过滤，这里把同批附件回填到当前会话。
     * 失败只 warn，不阻断 refresh。
     */
    private void backfillMaterialSessionId(String sessionId, List<String> attachmentIds) {
        List<String> ids = normalizeIds(attachmentIds);
        if (ids.isEmpty()) {
            return;
        }
        try {
            String placeholders = String.join(",", java.util.Collections.nCopies(ids.size(), "?"));
            String sql = "UPDATE legal_llm_token_usage SET session_id = ? "
                    + "WHERE attachment_id IN (" + placeholders + ") "
                    + "AND stage_code BETWEEN 101 AND 103 "
                    + "AND (session_id IS NULL OR session_id = '')";
            Object[] args = new Object[1 + ids.size()];
            args[0] = sessionId;
            for (int i = 0; i < ids.size(); i++) {
                args[i + 1] = ids.get(i);
            }
            jdbcTemplate.update(sql, args);
        } catch (Throwable e) {
            log.warn("材料 usage session_id 回填失败 sessionId={} attachmentCount={}：{}",
                    sessionId, ids.size(), e.getMessage(), e);
        }
    }

    private static List<String> normalizeIds(List<String> attachmentIds) {
        List<String> ids = new ArrayList<>();
        if (attachmentIds != null) {
            for (String id : attachmentIds) {
                if (StringUtils.hasText(id)) {
                    ids.add(id.trim());
                }
            }
        }
        return ids;
    }

    private String writeBreakdown(LlmUsageSessionAccumulator.Snapshot snap) {
        try {
            Map<String, Object> out = new LinkedHashMap<>();
            if (snap != null && snap.breakdown() != null) {
                snap.breakdown().forEach((code, agg) -> {
                    Map<String, Integer> cell = new LinkedHashMap<>();
                    cell.put("calls", agg.calls());
                    cell.put("total", agg.totalTokens());
                    out.put(String.valueOf(code), cell);
                });
            }
            return objectMapper.writeValueAsString(out);
        } catch (Exception e) {
            return "{}";
        }
    }

    @SuppressWarnings("unchecked")
    private Map<Integer, LlmUsageSessionAccumulator.StageAgg> parseBreakdown(Object raw) throws Exception {
        Map<Integer, LlmUsageSessionAccumulator.StageAgg> out = new LinkedHashMap<>();
        if (raw == null) {
            return out;
        }
        String json = raw instanceof byte[] bytes ? new String(bytes) : String.valueOf(raw);
        if (!StringUtils.hasText(json) || "null".equalsIgnoreCase(json.trim())) {
            return out;
        }
        Map<String, Object> root = objectMapper.readValue(json, Map.class);
        if (root == null) {
            return out;
        }
        for (Map.Entry<String, Object> e : root.entrySet()) {
            int code = Integer.parseInt(e.getKey());
            int calls = 0;
            int total = 0;
            if (e.getValue() instanceof Map<?, ?> cell) {
                calls = toInt(cell.get("calls"));
                total = toInt(cell.get("total"));
            }
            out.put(code, new LlmUsageSessionAccumulator.StageAgg(calls, total));
        }
        return out;
    }

    private static int toInt(Object v) {
        if (v == null) {
            return 0;
        }
        if (v instanceof Number n) {
            return n.intValue();
        }
        try {
            return Integer.parseInt(String.valueOf(v).trim());
        } catch (NumberFormatException e) {
            return 0;
        }
    }

    private void logSummary(String sessionId, List<String> attachmentIds) {
        LlmUsageSessionAccumulator.Snapshot snap = accumulator.snapshot(sessionId);
        StringBuilder sb = new StringBuilder();
        sb.append("案情分析 token 汇总 sessionId=").append(sessionId);
        if (snap != null) {
            sb.append(" 合计(分析)=").append(snap.totalTokens())
                    .append(" 次=").append(snap.callCount());
            snap.breakdown().forEach((code, agg) -> {
                LlmCallStageEnum st = LlmCallStageEnum.getByCode(code);
                String name = st == null ? String.valueOf(code) : st.getDesc();
                sb.append("\n  ").append(name).append(" 次=").append(agg.calls())
                        .append(" token=").append(agg.totalTokens());
            });
        } else {
            sb.append(" 合计(分析)=0（账本为空）");
        }
        MaterialAgg m = queryMaterial(attachmentIds);
        if (m.lookupFailed) {
            sb.append("\n  材料识别(不计入合计) 反查失败 附件=").append(m.attachmentCount)
                    .append(" 次=0 token=0 反查不到=all");
        } else {
            sb.append("\n  材料识别(不计入合计) 附件=").append(m.attachmentCount)
                    .append(" 次=").append(m.callCount)
                    .append(" token=").append(m.totalTokens)
                    .append(" 反查不到=").append(m.missingCount);
        }
        log.info(sb.toString());
    }

    private record MaterialAgg(
            int attachmentCount, int callCount, int totalTokens, int missingCount, boolean lookupFailed) {
    }
}
