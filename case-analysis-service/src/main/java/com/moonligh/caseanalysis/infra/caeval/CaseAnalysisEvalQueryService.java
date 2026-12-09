package com.moonligh.caseanalysis.infra.caeval;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.moonligh.caseanalysis.domain.caseanalysis.enums.CaseAnalysisEvalAiStatusEnum;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

/**
 * 旁路评测详情查询 / 人工复核落库（供律师打分详情页）。
 */
@Service
@RequiredArgsConstructor
public class CaseAnalysisEvalQueryService {

    private final CaseAnalysisEvalProperties properties;
    private final ObjectMapper objectMapper;
    private final CaseAnalysisEvalReporter reporter;

    public Map<String, Object> listBySession(String sessionId) {
        JdbcTemplate jdbc = reporter.jdbcOrNull();
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("enabled", properties.isEnabled() && jdbc != null);
        if (jdbc == null || !StringUtils.hasText(sessionId)) {
            out.put("runs", List.of());
            return out;
        }
        List<Map<String, Object>> rows = jdbc.queryForList(
                """
                SELECT r.id, r.checkpoint, r.scorecard_id AS scorecardId, r.ai_total AS aiTotal,
                       r.ai_status AS aiStatus, r.ai_reason AS aiReason, r.user_total AS userTotal,
                       r.user_comment AS userComment, r.user_scorer AS userScorer,
                       r.create_dt AS createDt, s.name AS scorecardName, s.code AS scorecardCode
                FROM legal_eval_run r
                LEFT JOIN legal_eval_scorecard s ON s.id = r.scorecard_id
                WHERE r.session_id=?
                ORDER BY r.checkpoint, r.id DESC
                """,
                sessionId);
        out.put("sessionId", sessionId);
        out.put("runs", rows);
        return out;
    }

    public Map<String, Object> detail(String sessionId, Long runId) throws Exception {
        JdbcTemplate jdbc = reporter.jdbcOrNull();
        Map<String, Object> out = new LinkedHashMap<>();
        if (jdbc == null || runId == null) {
            out.put("ok", false);
            out.put("message", "评测未启用或 runId 无效");
            return out;
        }
        List<Map<String, Object>> runs = jdbc.queryForList(
                """
                SELECT r.id, r.session_id AS sessionId, r.checkpoint, r.scorecard_id AS scorecardId,
                       r.prompt_versions AS promptVersions, r.model_name AS modelName,
                       r.input_json AS inputJson, r.output_json AS outputJson, r.expected_json AS expectedJson,
                       r.ai_scores_json AS aiScoresJson, r.ai_total AS aiTotal, r.ai_reason AS aiReason,
                       r.ai_status AS aiStatus, r.user_scores_json AS userScoresJson, r.user_total AS userTotal,
                       r.user_comment AS userComment, r.user_scorer AS userScorer, r.user_scored_at AS userScoredAt,
                       r.create_dt AS createDt,
                       s.code AS scorecardCode, s.name AS scorecardName, s.dimensions_json AS dimensionsJson
                FROM legal_eval_run r
                LEFT JOIN legal_eval_scorecard s ON s.id = r.scorecard_id
                WHERE r.id=? AND r.session_id=?
                """,
                runId, sessionId);
        if (runs.isEmpty()) {
            out.put("ok", false);
            out.put("message", "记录不存在");
            return out;
        }
        Map<String, Object> run = runs.get(0);
        List<Map<String, Object>> dims = parseDims(str(run.get("dimensionsJson")));
        Map<String, Object> aiPayload = parseAiScores(str(run.get("aiScoresJson")));
        @SuppressWarnings("unchecked")
        Map<String, Object> scores = aiPayload.get("scores") instanceof Map
                ? (Map<String, Object>) aiPayload.get("scores")
                : Map.of();
        @SuppressWarnings("unchecked")
        List<String> hardFails = aiPayload.get("hardFails") instanceof List
                ? (List<String>) aiPayload.get("hardFails")
                : List.of();
        @SuppressWarnings("unchecked")
        Map<String, Object> itemReasons = aiPayload.get("itemReasons") instanceof Map
                ? (Map<String, Object>) aiPayload.get("itemReasons")
                : Map.of();
        @SuppressWarnings("unchecked")
        Map<String, Object> itemAnchors = aiPayload.get("itemAnchors") instanceof Map
                ? (Map<String, Object>) aiPayload.get("itemAnchors")
                : Map.of();
        @SuppressWarnings("unchecked")
        List<String> trustSignalsStored = aiPayload.get("trustSignals") instanceof List
                ? (List<String>) aiPayload.get("trustSignals")
                : List.of();

        String trustLevel = str(aiPayload.get("trustLevel"));
        List<String> trustSignals = new ArrayList<>(trustSignalsStored);
        if (!StringUtils.hasText(trustLevel)) {
            double cov = LawyerEvalTrustResolver.anchorCoverage(itemAnchors, dims.size());
            LawyerEvalTrustResolver.Result tr =
                    LawyerEvalTrustResolver.resolve(hardFails, scores, dims, cov);
            trustLevel = tr.level().name();
            trustSignals = new ArrayList<>(tr.signals());
        }

        List<Map<String, Object>> items = new ArrayList<>();
        for (Map<String, Object> d : dims) {
            String code = String.valueOf(d.get("code"));
            Map<String, Object> item = new LinkedHashMap<>(d);
            item.put("aiScore", scores.get(code));
            item.put("itemReason", itemReasons.get(code));
            item.put("itemAnchor", itemAnchors.get(code));
            item.put("hardFailed", hardFails.contains(code));
            items.add(item);
        }

        Map<String, Object> byDim = groupByLawyerDim(items);

        out.put("ok", true);
        out.put("runId", run.get("id"));
        out.put("sessionId", run.get("sessionId"));
        out.put("checkpoint", run.get("checkpoint"));
        Map<String, Object> scorecard = new LinkedHashMap<>();
        scorecard.put("id", run.get("scorecardId"));
        scorecard.put("code", run.get("scorecardCode"));
        scorecard.put("name", run.get("scorecardName"));
        scorecard.put("rulesVersion", aiPayload.getOrDefault("rulesVersion", "lawyer-v1"));
        out.put("scorecard", scorecard);
        out.put("promptVersions", run.get("promptVersions"));
        out.put("modelName", run.get("modelName"));
        out.put("input", parseJsonLoose(str(run.get("inputJson"))));
        out.put("output", parseJsonLoose(str(run.get("outputJson"))));
        out.put("expected", parseJsonLoose(str(run.get("expectedJson"))));
        Map<String, Object> ai = new LinkedHashMap<>();
        ai.put("status", run.get("aiStatus"));
        ai.put("total", run.get("aiTotal"));
        ai.put("reason", run.get("aiReason"));
        ai.put("scores", scores);
        ai.put("itemReasons", itemReasons);
        ai.put("itemAnchors", itemAnchors);
        ai.put("hardFails", hardFails);
        ai.put("trustLevel", trustLevel);
        ai.put("trustSignals", trustSignals);
        out.put("ai", ai);
        Map<String, Object> user = new LinkedHashMap<>();
        user.put("total", run.get("userTotal"));
        user.put("scores", parseJsonLoose(str(run.get("userScoresJson"))));
        user.put("comment", run.get("userComment"));
        user.put("scorer", run.get("userScorer"));
        user.put("scoredAt", run.get("userScoredAt"));
        out.put("user", user);
        out.put("items", items);
        out.put("byLawyerDim", byDim);
        out.put("createDt", run.get("createDt"));
        return out;
    }

    public Map<String, Object> saveHumanReview(
            String sessionId, Long runId, Map<String, Object> scores,
            BigDecimal total, String comment, String scorer)
            throws Exception {
        JdbcTemplate jdbc = reporter.jdbcOrNull();
        Map<String, Object> out = new LinkedHashMap<>();
        if (jdbc == null || runId == null) {
            out.put("ok", false);
            out.put("message", "评测未启用或 runId 无效");
            return out;
        }
        String scoresJson = scores == null ? null : objectMapper.writeValueAsString(scores);
        int n = jdbc.update(
                """
                UPDATE legal_eval_run
                SET user_scores_json=?, user_total=?, user_comment=?, user_scorer=?, user_scored_at=NOW()
                WHERE id=? AND session_id=?
                """,
                scoresJson,
                total,
                truncate(comment, 2000),
                truncate(scorer, 64),
                runId,
                sessionId);
        out.put("ok", n > 0);
        out.put("runId", runId);
        return out;
    }

    private List<Map<String, Object>> parseDims(String json) throws Exception {
        if (!StringUtils.hasText(json)) {
            return List.of();
        }
        return objectMapper.readValue(
                json, objectMapper.getTypeFactory().constructCollectionType(List.class, Map.class));
    }

    private Map<String, Object> parseAiScores(String json) throws Exception {
        if (!StringUtils.hasText(json)) {
            return Map.of();
        }
        JsonNode root = objectMapper.readTree(json);
        Map<String, Object> payload = new LinkedHashMap<>();
        if (root.has("scores") && root.path("scores").isObject()) {
            payload.put("scores", nodeToMap(root.path("scores")));
            payload.put("itemReasons", nodeToMap(root.path("itemReasons")));
            payload.put("itemAnchors", nodeToMap(root.path("itemAnchors")));
            payload.put("hardFails", nodeToStringList(root.path("hardFails")));
            payload.put("trustLevel", root.path("trustLevel").asText(""));
            payload.put("trustSignals", nodeToStringList(root.path("trustSignals")));
            payload.put("rulesVersion", root.path("rulesVersion").asText("lawyer-v1"));
            return payload;
        }
        // 兼容旧版：纯 scores map
        if (root.isObject()) {
            Map<String, Object> scores = new LinkedHashMap<>();
            Iterator<String> it = root.fieldNames();
            while (it.hasNext()) {
                String k = it.next();
                scores.put(k, root.path(k).asDouble());
            }
            payload.put("scores", scores);
        }
        return payload;
    }

    private Object parseJsonLoose(String json) {
        if (!StringUtils.hasText(json)) {
            return null;
        }
        try {
            return objectMapper.readValue(json, Object.class);
        } catch (Exception e) {
            return json;
        }
    }

    private static Map<String, Object> groupByLawyerDim(List<Map<String, Object>> items) {
        Map<String, Object> by = new LinkedHashMap<>();
        String[] names = {"", "真实性与来源", "数据完整性", "全链路一致性", "法律逻辑合规", "预测与检索合规", "结构与质检"};
        for (int d = 1; d <= 6; d++) {
            Map<String, Object> block = new LinkedHashMap<>();
            block.put("lawyerDim", d);
            block.put("name", names[d]);
            List<Map<String, Object>> list = new ArrayList<>();
            double max = 0;
            double got = 0;
            for (Map<String, Object> it : items) {
                Object ld = it.get("lawyerDim");
                int dim = ld instanceof Number n ? n.intValue() : 0;
                if (dim != d) {
                    continue;
                }
                list.add(it);
                max += toDouble(it.get("maxScore"), 0);
                got += toDouble(it.get("aiScore"), 0);
            }
            block.put("items", list);
            block.put("maxScore", max);
            block.put("aiScore", got);
            by.put(String.valueOf(d), block);
        }
        return by;
    }

    private static Map<String, Object> nodeToMap(JsonNode n) {
        Map<String, Object> m = new LinkedHashMap<>();
        if (n == null || !n.isObject()) {
            return m;
        }
        Iterator<String> it = n.fieldNames();
        while (it.hasNext()) {
            String k = it.next();
            JsonNode v = n.path(k);
            if (v.isNumber()) {
                m.put(k, v.asDouble());
            } else {
                m.put(k, v.asText(""));
            }
        }
        return m;
    }

    private static List<String> nodeToStringList(JsonNode n) {
        List<String> list = new ArrayList<>();
        if (n == null || !n.isArray()) {
            return list;
        }
        for (JsonNode x : n) {
            list.add(x.asText(""));
        }
        return list;
    }

    private static String str(Object o) {
        return o == null ? "" : String.valueOf(o);
    }

    private static String truncate(String s, int max) {
        if (s == null) {
            return null;
        }
        return s.length() <= max ? s : s.substring(0, max);
    }

    private static double toDouble(Object o, double def) {
        if (o == null) {
            return def;
        }
        if (o instanceof Number n) {
            return n.doubleValue();
        }
        try {
            return Double.parseDouble(String.valueOf(o));
        } catch (Exception e) {
            return def;
        }
    }
}
