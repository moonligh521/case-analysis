package com.moonligh.caseanalysis.infra.caeval;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.moonligh.caseanalysis.analysis.execution.CaseAnalysisEvaluationPlatformAdapter;
import com.moonligh.caseanalysis.domain.caseanalysis.enums.CaseAnalysisEvalAiStatusEnum;
import com.moonligh.caseanalysis.domain.caseanalysis.enums.CaseAnalysisEvalCheckpointEnum;
import com.moonligh.caseanalysis.domain.llmusage.enums.LlmCallStageEnum;
import com.moonligh.caseanalysis.infra.caprompt.CaseAnalysisModelCatalog;
import com.moonligh.caseanalysis.infra.caprompt.CaseAnalysisPromptProperties;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.sql.PreparedStatement;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutorService;
import lombok.extern.log4j.Log4j2;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.jdbc.support.GeneratedKeyHolder;
import org.springframework.jdbc.support.KeyHolder;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;
import org.springframework.web.client.RestClient;

/**
 * 旁路评测：在 5 个案情分析评测点异步落库 + AI 打分，不阻塞主链。
 */
@Log4j2
@Component
public class CaseAnalysisEvalReporter {

    private final CaseAnalysisEvalProperties properties;
    private final CaseAnalysisPromptProperties promptProperties;
    private final CaseAnalysisModelCatalog modelCatalog;
    private final ObjectMapper objectMapper;
    private final JdbcTemplate jdbc;
    private final ExecutorService evalExecutor;
    private final RestClient.Builder evalRestClientBuilder;
    @Autowired(required = false)
    private com.moonligh.caseanalysis.analysis.execution.ExecutionTraceScope executionTraceScope;
    @Autowired(required = false)
    private CaseAnalysisEvaluationPlatformAdapter evaluationAdapter;

    public CaseAnalysisEvalReporter(
            CaseAnalysisEvalProperties properties,
            CaseAnalysisPromptProperties promptProperties,
            CaseAnalysisModelCatalog modelCatalog,
            ObjectMapper objectMapper,
            @Autowired(required = false) @Qualifier("caseAnalysisEvalExecutor") ExecutorService evalExecutor,
            @Autowired(required = false) @Qualifier("evalRestClientBuilder") RestClient.Builder evalRestClientBuilder) {
        this.properties = properties;
        this.promptProperties = promptProperties;
        this.modelCatalog = modelCatalog;
        this.objectMapper = objectMapper;
        this.evalExecutor = evalExecutor;
        this.evalRestClientBuilder = evalRestClientBuilder;
        String url = StringUtils.hasText(properties.getUrl()) ? properties.getUrl() : promptProperties.getUrl();
        String user = StringUtils.hasText(properties.getUsername())
                ? properties.getUsername()
                : promptProperties.getUsername();
        String pass = StringUtils.hasText(properties.getPassword())
                ? properties.getPassword()
                : promptProperties.getPassword();
        if (properties.isEnabled() && StringUtils.hasText(url)) {
            DriverManagerDataSource ds = new DriverManagerDataSource();
            ds.setDriverClassName("com.mysql.cj.jdbc.Driver");
            ds.setUrl(url);
            ds.setUsername(user);
            ds.setPassword(pass);
            this.jdbc = new JdbcTemplate(ds);
            log.info("旁路评测已启用，案情分析 1–10（律师六维）");
        } else {
            this.jdbc = null;
            log.info("案情分析旁路评测未启用");
        }
    }

    /**
     * 异步记录一次旁路评测（失败不影响主链）。
     *
     * @param checkpoint 评测点：1–10 案情分析；11–31 文书起草
     */
    public void reportAsync(
            String sessionId,
            CaseAnalysisEvalCheckpointEnum checkpoint,
            Object input,
            Object output,
            String promptVersions) {
        if (checkpoint == null) {
            return;
        }
        reportAsync(sessionId, checkpoint.getCode(), input, output, promptVersions);
    }

    /** 供详情查询复用同一 JDBC（未启用时为 null）。 */
    public JdbcTemplate jdbcOrNull() {
        return jdbc;
    }

    public void reportAsync(
            String sessionId, int checkpoint, Object input, Object output, String promptVersions) {
        if (!properties.isEnabled() || jdbc == null || checkpoint <= 0 || !StringUtils.hasText(sessionId)) {
            return;
        }
        Runnable task = () -> {
            try {
                Long runId = insertPending(sessionId, checkpoint, input, output, promptVersions);
                try {
                    if (evaluationAdapter != null) {
                        String executionRunId =
                                executionTraceScope == null ? null : executionTraceScope.current().runId();
                        evaluationAdapter.record(sessionId, checkpoint, executionRunId, null, "PENDING");
                    }
                } catch (RuntimeException observationFailure) {
                    log.warn("平台评测双写失败 sessionId={} checkpoint={}：{}",
                            sessionId, checkpoint, observationFailure.getMessage());
                }
                if (runId != null && properties.isRunAi()) {
                    scoreAi(runId);
                } else if (runId != null) {
                    jdbc.update(
                            "UPDATE legal_eval_run SET ai_status=? WHERE id=?",
                            CaseAnalysisEvalAiStatusEnum.SKIPPED.getCode(),
                            runId);
                }
            } catch (Exception e) {
                log.warn("旁路评测失败 sessionId={} checkpoint={}：{}", sessionId, checkpoint, e.getMessage());
            }
        };
        if (evalExecutor != null) {
            evalExecutor.execute(task);
        } else {
            CompletableFuture.runAsync(task);
        }
    }

    private Long insertPending(
            String sessionId, int checkpoint, Object input, Object output, String promptVersions)
            throws Exception {
        Long scorecardId = null;
        List<Map<String, Object>> sc = jdbc.queryForList(
                """
                SELECT id FROM legal_eval_scorecard
                WHERE checkpoint=? AND current_flag=1 AND enabled=1
                ORDER BY id DESC LIMIT 1
                """,
                checkpoint);
        if (!sc.isEmpty()) {
            scorecardId = ((Number) sc.get(0).get("id")).longValue();
        }

        Long sampleId = null;
        String expected = null;
        List<Map<String, Object>> samples;
        if (DocumentDraftEvalCheckpoints.useGlobalSample(checkpoint)) {
            samples = jdbc.queryForList(
                    """
                    SELECT id, expected_json AS expectedJson FROM legal_eval_sample
                    WHERE enabled=1 AND (checkpoint=? OR checkpoint=0)
                    ORDER BY CASE WHEN checkpoint=? THEN 0 ELSE 1 END, id DESC LIMIT 1
                    """,
                    checkpoint,
                    checkpoint);
        } else {
            samples = jdbc.queryForList(
                    """
                    SELECT id, expected_json AS expectedJson FROM legal_eval_sample
                    WHERE enabled=1 AND checkpoint=?
                    ORDER BY id DESC LIMIT 1
                    """,
                    checkpoint);
        }
        if (!samples.isEmpty()) {
            sampleId = ((Number) samples.get(0).get("id")).longValue();
            Object ej = samples.get(0).get("expectedJson");
            expected = ej == null ? null : String.valueOf(ej);
        }

        String inputJson = toJson(input);
        String outputJson = toJson(output);
        Long modelId = modelCatalog.currentModelId();
        String modelName = modelCatalog.currentModelLabel();

        KeyHolder kh = new GeneratedKeyHolder();
        Long finalScorecardId = scorecardId;
        Long finalSampleId = sampleId;
        String finalExpected = expected;
        var handle = executionTraceScope == null
                ? null
                : executionTraceScope.current();
        String executionRunId = handle == null ? null : handle.runId();
        String traceId = handle == null ? null : handle.traceId();
        String inputDigest = com.moonligh.caseanalysis.analysis.execution.ExecutionDigests.sha256Hex(inputJson);
        String outputDigest = com.moonligh.caseanalysis.analysis.execution.ExecutionDigests.sha256Hex(outputJson);
        try {
            jdbc.update(
                    con -> {
                        PreparedStatement ps = con.prepareStatement(
                                """
                                INSERT INTO legal_eval_run
                                (session_id, checkpoint, scorecard_id, sample_id, prompt_versions,
                                 model_id, model_name, input_json, output_json, expected_json, ai_status,
                                 execution_run_id, trace_id, manifest_hash, input_digest, output_digest)
                                VALUES (?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?)
                                """,
                                Statement.RETURN_GENERATED_KEYS);
                        ps.setString(1, sessionId);
                        ps.setInt(2, checkpoint);
                        if (finalScorecardId == null) {
                            ps.setObject(3, null);
                        } else {
                            ps.setLong(3, finalScorecardId);
                        }
                        if (finalSampleId == null) {
                            ps.setObject(4, null);
                        } else {
                            ps.setLong(4, finalSampleId);
                        }
                        ps.setString(5, StringUtils.hasText(promptVersions) ? promptVersions : null);
                        if (modelId == null) {
                            ps.setObject(6, null);
                        } else {
                            ps.setLong(6, modelId);
                        }
                        ps.setString(7, modelName);
                        ps.setString(8, inputJson);
                        ps.setString(9, outputJson);
                        ps.setString(10, finalExpected);
                        ps.setInt(11, CaseAnalysisEvalAiStatusEnum.PENDING.getCode());
                        ps.setString(12, executionRunId);
                        ps.setString(13, traceId);
                        ps.setString(14, promptVersions);
                        ps.setString(15, inputDigest);
                        ps.setString(16, outputDigest);
                        return ps;
                    },
                    kh);
        } catch (Exception ignored) {
            jdbc.update(
                    con -> {
                        PreparedStatement ps = con.prepareStatement(
                                """
                                INSERT INTO legal_eval_run
                                (session_id, checkpoint, scorecard_id, sample_id, prompt_versions,
                                 model_id, model_name, input_json, output_json, expected_json, ai_status)
                                VALUES (?,?,?,?,?,?,?,?,?,?,?)
                                """,
                                Statement.RETURN_GENERATED_KEYS);
                        ps.setString(1, sessionId);
                        ps.setInt(2, checkpoint);
                        if (finalScorecardId == null) {
                            ps.setObject(3, null);
                        } else {
                            ps.setLong(3, finalScorecardId);
                        }
                        if (finalSampleId == null) {
                            ps.setObject(4, null);
                        } else {
                            ps.setLong(4, finalSampleId);
                        }
                        ps.setString(5, StringUtils.hasText(promptVersions) ? promptVersions : null);
                        if (modelId == null) {
                            ps.setObject(6, null);
                        } else {
                            ps.setLong(6, modelId);
                        }
                        ps.setString(7, modelName);
                        ps.setString(8, inputJson);
                        ps.setString(9, outputJson);
                        ps.setString(10, finalExpected);
                        ps.setInt(11, CaseAnalysisEvalAiStatusEnum.PENDING.getCode());
                        return ps;
                    },
                    kh);
        }
        Number key = kh.getKey();
        Long runId = key == null ? null : key.longValue();
        log.info("旁路评测已落库 runId={} sessionId={} checkpoint={}", runId, sessionId, checkpoint);
        return runId;
    }

    private void scoreAi(Long runId) {
        long t0 = System.currentTimeMillis();
        try {
            List<Map<String, Object>> runs = jdbc.queryForList(
                    """
                    SELECT r.id, r.checkpoint, r.input_json AS inputJson, r.output_json AS outputJson,
                           r.expected_json AS expectedJson, r.scorecard_id AS scorecardId,
                           s.dimensions_json AS dimensionsJson, s.name AS scorecardName
                    FROM legal_eval_run r
                    LEFT JOIN legal_eval_scorecard s ON s.id = r.scorecard_id
                    WHERE r.id=?
                    """,
                    runId);
            if (runs.isEmpty()) {
                return;
            }
            Map<String, Object> run = runs.get(0);
            String dimsJson = run.get("dimensionsJson") == null ? "[]" : String.valueOf(run.get("dimensionsJson"));
            List<Map<String, Object>> dims = objectMapper.readValue(
                    dimsJson, objectMapper.getTypeFactory().constructCollectionType(List.class, Map.class));

            Map<String, Object> user = new LinkedHashMap<>();
            user.put("checkpoint", run.get("checkpoint"));
            user.put("dimensions", dims);
            user.put("input", truncate(str(run.get("inputJson")), 6000));
            user.put("output", truncate(str(run.get("outputJson")), 8000));
            user.put("expected", truncate(str(run.get("expectedJson")), 4000));

            int checkpoint = 0;
            Object cp = run.get("checkpoint");
            if (cp instanceof Number n) {
                checkpoint = n.intValue();
            }
            String system = scoringSystemPrompt(checkpoint);
            ChatClient.ChatClientRequestSpec spec = modelCatalog.evalPrompt(
                    LlmCallStageEnum.EVAL_SCORE,
                    evalRestClientBuilder,
                    properties.getAiModel(),
                    properties.getAiModelId());
            String raw = spec.system(system).user(objectMapper.writeValueAsString(user)).call().content();
            JsonNode root = objectMapper.readTree(extractJson(raw));
            Map<String, Object> scores = new LinkedHashMap<>();
            JsonNode scoresNode = root.path("scores");
            if (scoresNode.isObject()) {
                Iterator<String> it = scoresNode.fieldNames();
                while (it.hasNext()) {
                    String k = it.next();
                    scores.put(k, scoresNode.path(k).asDouble());
                }
            }
            Map<String, Object> itemReasons = readStringMap(root.path("itemReasons"));
            Map<String, Object> itemAnchors = readStringMap(root.path("itemAnchors"));
            List<String> hardFails = readStringList(root.path("hardFails"));
            hardFails = mergeHardFailsFromScores(dims, scores, hardFails);

            BigDecimal total = weightedTotal(dims, scores);
            if (root.has("total") && !root.path("total").isNull()) {
                total = BigDecimal.valueOf(root.path("total").asDouble()).setScale(2, RoundingMode.HALF_UP);
            }
            String reason = root.path("reason").asText("");

            double cov = LawyerEvalTrustResolver.anchorCoverage(itemAnchors, dims == null ? 0 : dims.size());
            LawyerEvalTrustResolver.Result trust =
                    LawyerEvalTrustResolver.resolve(hardFails, scores, dims, cov);

            Map<String, Object> scoresPayload = new LinkedHashMap<>();
            scoresPayload.put("scores", scores);
            scoresPayload.put("itemReasons", itemReasons);
            scoresPayload.put("itemAnchors", itemAnchors);
            scoresPayload.put("hardFails", hardFails);
            scoresPayload.put("trustLevel", trust.level().name());
            scoresPayload.put("trustSignals", trust.signals());
            scoresPayload.put("rulesVersion", checkpoint <= 10 ? "lawyer-v1" : "doc-draft-v1");
            scoresPayload.put("schema", "eval-score-v2");

            jdbc.update(
                    """
                    UPDATE legal_eval_run
                    SET ai_scores_json=?, ai_total=?, ai_reason=?, ai_status=?, duration_ms=?
                    WHERE id=?
                    """,
                    objectMapper.writeValueAsString(scoresPayload),
                    total,
                    truncate(reason, 2000),
                    CaseAnalysisEvalAiStatusEnum.DONE.getCode(),
                    (int) (System.currentTimeMillis() - t0),
                    runId);
        } catch (Exception e) {
            jdbc.update(
                    """
                    UPDATE legal_eval_run SET ai_status=?, ai_reason=?, duration_ms=? WHERE id=?
                    """,
                    CaseAnalysisEvalAiStatusEnum.FAILED.getCode(),
                    truncate(e.getMessage(), 500),
                    (int) (System.currentTimeMillis() - t0),
                    runId);
            log.warn("旁路 AI 打分失败 runId={}：{}", runId, e.getMessage());
        }
    }

    private static String scoringSystemPrompt(int checkpoint) {
        if (checkpoint >= 11) {
            return """
                    你是法律文书起草内测评分员。严格按打分表各维度打分（0~maxScore）。
                    对照输入材料与实际成稿 / 模版正文 / OCR 摘录。不要套用案情分析质检规则。
                    只输出一个 JSON 对象：
                    {"scores":{"维度code":数字},"itemReasons":{"维度code":"一句话"},"itemAnchors":{"维度code":"输入或输出短摘录"},"hardFails":[],"total":加权总分0-100,"reason":"不超过200字中文理由"}
                    """;
        }
        return """
                你是法律 AI 内测评分员，打分对齐《案情分析业务评分标准》律师六维。
                严格按 dimensions 中每项的 code / maxScore / deductRule / hardFail 打分（得分 0~maxScore）。
                对照 input、output、expected；旁路评测只度量、不改写业务结果。
                硬失败项（hardFail=true）一旦触发：该项给 0，并把该 code 写入 hardFails。
                若 output 含 results 与 guard：成果非空时不得仅因 guard.issues 把可用性打成 0；
                成果实质为空且含 EMPTY_PURIFY_REJECTED 时，在 reason 注明质检误杀可能。
                每项必须给 itemReasons（一句话扣分/给分依据），尽量给 itemAnchors（指向输出或输入中的短摘录；无则空串）。
                只输出一个 JSON 对象：
                {"scores":{"维度code":数字},"itemReasons":{"维度code":"一句话"},"itemAnchors":{"维度code":"短摘录或空"},"hardFails":["维度code"],"total":加权总分0-100,"reason":"不超过200字中文总评"}
                """;
    }

    private static Map<String, Object> readStringMap(JsonNode n) {
        Map<String, Object> m = new LinkedHashMap<>();
        if (n == null || !n.isObject()) {
            return m;
        }
        Iterator<String> it = n.fieldNames();
        while (it.hasNext()) {
            String k = it.next();
            m.put(k, n.path(k).asText(""));
        }
        return m;
    }

    private static List<String> readStringList(JsonNode n) {
        List<String> list = new ArrayList<>();
        if (n == null || !n.isArray()) {
            return list;
        }
        for (JsonNode x : n) {
            String s = x.asText("");
            if (StringUtils.hasText(s)) {
                list.add(s);
            }
        }
        return list;
    }

    /** 硬失败维得 0 分时补记 hardFails，避免模型漏报。 */
    private static List<String> mergeHardFailsFromScores(
            List<Map<String, Object>> dims, Map<String, Object> scores, List<String> reported) {
        List<String> out = new ArrayList<>();
        if (reported != null) {
            for (String c : reported) {
                if (StringUtils.hasText(c) && !out.contains(c)) {
                    out.add(c);
                }
            }
        }
        if (dims == null) {
            return out;
        }
        for (Map<String, Object> d : dims) {
            if (!Boolean.TRUE.equals(d.get("hardFail")) && !"true".equalsIgnoreCase(String.valueOf(d.get("hardFail")))) {
                continue;
            }
            String code = String.valueOf(d.get("code"));
            double max = toDouble(d.get("maxScore"), 0);
            double score = toDouble(scores.get(code), max);
            if (max > 0 && score <= 0 && !out.contains(code)) {
                out.add(code);
            }
        }
        return out;
    }

    private static BigDecimal weightedTotal(List<Map<String, Object>> dims, Map<String, Object> scores) {
        BigDecimal sum = BigDecimal.ZERO;
        if (dims == null) {
            return sum;
        }
        for (Map<String, Object> d : dims) {
            String code = String.valueOf(d.get("code"));
            double weight = toDouble(d.get("weight"), 0);
            double max = toDouble(d.get("maxScore"), 10);
            double score = toDouble(scores.get(code), 0);
            if (max <= 0) {
                continue;
            }
            double ratio = Math.max(0, Math.min(score, max)) / max;
            sum = sum.add(BigDecimal.valueOf(weight * ratio));
        }
        return sum.setScale(2, RoundingMode.HALF_UP);
    }

    private String toJson(Object o) throws Exception {
        if (o == null) {
            return null;
        }
        if (o instanceof String s) {
            return s;
        }
        return objectMapper.writeValueAsString(o);
    }

    private static String extractJson(String text) {
        if (!StringUtils.hasText(text)) {
            return "{}";
        }
        String t = text.trim();
        int i = t.indexOf('{');
        int j = t.lastIndexOf('}');
        return i >= 0 && j > i ? t.substring(i, j + 1) : t;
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

    private static String str(Object o) {
        return o == null ? "" : String.valueOf(o);
    }

    private static String truncate(String s, int max) {
        if (s == null) {
            return "";
        }
        return s.length() <= max ? s : s.substring(0, max);
    }
}
