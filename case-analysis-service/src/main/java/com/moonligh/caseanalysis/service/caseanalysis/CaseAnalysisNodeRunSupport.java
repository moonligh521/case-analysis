package com.moonligh.caseanalysis.service.caseanalysis;

import com.moonligh.caseanalysis.domain.caseanalysis.enums.CaseAnalysisIssueCategory;
import com.moonligh.caseanalysis.domain.caseanalysis.model.NodeQualityReport;
import com.moonligh.caseanalysis.domain.caseanalysis.model.NodeRunRecord;
import com.moonligh.caseanalysis.infra.caseanalysis.CaseAnalysisSessionDocument;
import com.moonligh.caseanalysis.service.caseanalysis.slo.AnalysisRunBudget;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * nodeRuns 环形缓冲辅助：写入、完成、失败与 supersede。
 *
 * <p>targetRef 示例：{@code disputeId=d1}、{@code tab=judgment}（tab 键建议小写）。
 */
public final class CaseAnalysisNodeRunSupport {

    static final int MAX_RUNS = 50;
    static final int MAX_ERROR_MESSAGE = 500;

    static final String STATUS_QUEUED = "QUEUED";
    static final String STATUS_RUNNING = "RUNNING";
    static final String STATUS_SUCCEEDED = "SUCCEEDED";
    static final String STATUS_FAILED = "FAILED";
    /** 有输出但质量/就绪未通过，不可进入下游。 */
    public static final String STATUS_BLOCKED = "BLOCKED";
    static final String STATUS_SUPERSEDED = "SUPERSEDED";

    private CaseAnalysisNodeRunSupport() {
    }

    public static String start(
            CaseAnalysisSessionDocument doc, String step, String promptNode, String targetRef) {
        return start(doc, step, promptNode, targetRef, UUID.randomUUID().toString());
    }

    /** 与节点运行表双写时传入同一 runId；已存在则不追加重复快照。 */
    public static String start(
            CaseAnalysisSessionDocument doc,
            String step,
            String promptNode,
            String targetRef,
            String runId) {
        String id = runId == null || runId.isBlank() ? UUID.randomUUID().toString() : runId;
        if (findRun(doc, id).isPresent()) {
            return id;
        }
        String now = Instant.now().toString();
        NodeRunRecord record = NodeRunRecord.builder()
                .runId(id)
                .step(step)
                .promptNode(promptNode)
                .targetRef(targetRef)
                .status(STATUS_RUNNING)
                .queuedAt(now)
                .startedAt(now)
                .attempt(1)
                .build();
        List<NodeRunRecord> runs = ensureRuns(doc);
        runs.add(record);
        trimRing(runs);
        return id;
    }

    public static void succeed(CaseAnalysisSessionDocument doc, String runId, Map<String, Object> meta) {
        findRun(doc, runId).ifPresent(run -> {
            run.setStatus(STATUS_SUCCEEDED);
            String finished = Instant.now().toString();
            run.setFinishedAt(finished);
            if (run.getStartedAt() != null) {
                try {
                    run.setElapsedMs(Duration.between(Instant.parse(run.getStartedAt()), Instant.parse(finished)).toMillis());
                } catch (RuntimeException ignored) {
                    // ignore parse errors on legacy timestamps
                }
            }
            Map<String, Object> merged = new java.util.LinkedHashMap<>();
            if (run.getMeta() != null) merged.putAll(run.getMeta());
            if (meta != null) {
                merged.putAll(meta);
                applyMetricFields(run, meta);
            }
            if (run.getElapsedMs() != null) merged.putIfAbsent("elapsedMs", run.getElapsedMs());
            run.setMeta(merged);
        });
    }

    /** 运行中即可写入上下文/检索证据；完成时 succeed 会保留并合并该元数据。 */
    public static void mergeMeta(CaseAnalysisSessionDocument doc, String runId, Map<String, Object> meta) {
        if (meta == null || meta.isEmpty()) return;
        findRun(doc, runId).ifPresent(run -> {
            Map<String, Object> merged = new java.util.LinkedHashMap<>();
            if (run.getMeta() != null) merged.putAll(run.getMeta());
            merged.putAll(meta);
            run.setMeta(merged);
        });
    }

    public static void fail(
            CaseAnalysisSessionDocument doc, String runId, String errorCode, String message) {
        findRun(doc, runId).ifPresent(run -> {
            run.setStatus(STATUS_FAILED);
            run.setErrorCode(errorCode);
            run.setFailureCode(errorCode);
            run.setErrorMessage(truncateErrorMessage(message));
            String finished = Instant.now().toString();
            run.setFinishedAt(finished);
            if (run.getStartedAt() != null) {
                try {
                    run.setElapsedMs(Duration.between(Instant.parse(run.getStartedAt()), Instant.parse(finished)).toMillis());
                } catch (RuntimeException ignored) {
                }
            }
            Map<String, Object> meta = new java.util.LinkedHashMap<>();
            if (run.getMeta() != null) meta.putAll(run.getMeta());
            meta.put("issueCategory", categorize(message).name());
            if (run.getElapsedMs() != null) meta.put("elapsedMs", run.getElapsedMs());
            run.setMeta(meta);
        });
    }

    public static void markFirstToken(CaseAnalysisSessionDocument doc, String runId) {
        findRun(doc, runId).ifPresent(run -> {
            if (run.getFirstTokenAt() == null) {
                run.setFirstTokenAt(Instant.now().toString());
            }
        });
    }

    public static void markRequestSent(CaseAnalysisSessionDocument doc, String runId) {
        findRun(doc, runId).ifPresent(run -> {
            if (run.getRequestSentAt() == null) {
                run.setRequestSentAt(Instant.now().toString());
            }
        });
    }

    public static void recordModelUsage(
            CaseAnalysisSessionDocument doc,
            String runId,
            String modelName,
            Integer inputTokens,
            Integer outputTokens,
            String deadlineExceededPhase) {
        findRun(doc, runId).ifPresent(run -> {
            if (modelName != null && !modelName.isBlank()) {
                run.setModelName(modelName);
            }
            if (inputTokens != null) {
                run.setInputTokens(inputTokens);
            }
            if (outputTokens != null) {
                run.setOutputTokens(outputTokens);
            }
            if (deadlineExceededPhase != null && !deadlineExceededPhase.isBlank()) {
                run.setDeadlineExceededPhase(deadlineExceededPhase);
            }
        });
    }

    public static void cancel(CaseAnalysisSessionDocument doc, String runId, String failureCode, String message) {
        findRun(doc, runId).ifPresent(run -> {
            run.setStatus("CANCELLED");
            run.setCancelled(true);
            run.setFailureCode(failureCode);
            run.setErrorCode(failureCode);
            run.setErrorMessage(truncateErrorMessage(message));
            run.setFinishedAt(Instant.now().toString());
        });
    }

    public static void bindBudget(CaseAnalysisSessionDocument doc, String runId, AnalysisRunBudget budget) {
        if (budget == null) {
            return;
        }
        mergeMeta(doc, runId, Map.of(
                "budgetMs", budget.remainingMs(),
                "deadlineStatus", budget.status().name(),
                "analysisStartedAtMs", budget.startedAtMs()));
        findRun(doc, runId).ifPresent(r -> {
            r.setBudgetMs(budget.remainingMs());
            r.setDeadlineStatus(budget.status().name());
        });
    }

    public static void recordContextMetrics(
            CaseAnalysisSessionDocument doc,
            String runId,
            int candidateFacts,
            int includedFacts,
            List<Map<String, Object>> trimmed) {
        findRun(doc, runId).ifPresent(r -> {
            r.setCandidateFacts(candidateFacts);
            r.setIncludedFacts(includedFacts);
        });
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("candidateFacts", candidateFacts);
        m.put("includedFacts", includedFacts);
        if (trimmed != null) {
            m.put("trimmed", trimmed);
        }
        mergeMeta(doc, runId, m);
    }

    public static void recordQuality(CaseAnalysisSessionDocument doc, String runId, NodeQualityReport report) {
        if (report == null) {
            return;
        }
        if (report.getPhase() == null || report.getPhase().isBlank()) {
            report.setPhase("LOCAL");
        }
        findRun(doc, runId).ifPresent(r -> {
            r.setQualityScore(report.getScore());
            r.setQualityStatus(report.getStatus() == null ? null : report.getStatus().name());
        });
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("qualityScore", report.getScore());
        m.put("qualityStatus", report.getStatus() == null ? null : report.getStatus().name());
        m.put("qualityPhase", report.getPhase());
        m.put("quality", report);
        mergeMeta(doc, runId, m);
    }

    /** P11 终检回写：挂到对应节点最近一次 run 的 meta，不覆盖 LOCAL qualityScore。 */
    public static void recordFinalQualityHint(CaseAnalysisSessionDocument doc, NodeQualityReport report) {
        if (doc == null || report == null || report.getNodeCode() == null || report.getNodeCode().isBlank()) {
            return;
        }
        if (doc.getNodeRuns() == null) {
            return;
        }
        for (int i = doc.getNodeRuns().size() - 1; i >= 0; i--) {
            NodeRunRecord run = doc.getNodeRuns().get(i);
            if (run == null || !report.getNodeCode().equals(run.getPromptNode())) {
                continue;
            }
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("finalQualityScore", report.getScore());
            m.put("finalQualityStatus", report.getStatus() == null ? null : report.getStatus().name());
            m.put("finalQualityPassed", report.passed());
            m.put("qualityPhaseFinal", "FINAL");
            mergeMeta(doc, run.getRunId(), m);
            return;
        }
    }

    /**
     * 质量/就绪阻断收口：状态为 {@link #STATUS_BLOCKED}（非 FAILED），保留 meta 供审计。
     */
    public static void block(CaseAnalysisSessionDocument doc, String runId, String code, String message) {
        findRun(doc, runId).ifPresent(run -> {
            run.setStatus(STATUS_BLOCKED);
            run.setErrorCode(code == null ? "BLOCKED" : code);
            run.setFailureCode(code == null ? "BLOCKED" : code);
            run.setErrorMessage(truncateErrorMessage(message));
            String finished = Instant.now().toString();
            run.setFinishedAt(finished);
            if (run.getStartedAt() != null) {
                try {
                    run.setElapsedMs(Duration.between(Instant.parse(run.getStartedAt()), Instant.parse(finished)).toMillis());
                } catch (RuntimeException ignored) {
                }
            }
            Map<String, Object> meta = new LinkedHashMap<>();
            if (run.getMeta() != null) {
                meta.putAll(run.getMeta());
            }
            meta.put("blocked", true);
            meta.put("blockedCode", code == null ? "" : code);
            if (run.getElapsedMs() != null) {
                meta.put("elapsedMs", run.getElapsedMs());
            }
            run.setMeta(meta);
        });
    }

    public static void block(CaseAnalysisSessionDocument doc, String runId, String code, String message,
            Map<String, Object> extraMeta) {
        block(doc, runId, code, message);
        if (extraMeta != null && !extraMeta.isEmpty()) {
            mergeMeta(doc, runId, extraMeta);
        }
    }

    private static void applyMetricFields(NodeRunRecord run, Map<String, Object> meta) {
        if (meta.get("inputChars") instanceof Number n) run.setInputChars(n.intValue());
        if (meta.get("outputChars") instanceof Number n) run.setOutputChars(n.intValue());
        if (meta.get("attempt") instanceof Number n) run.setAttempt(n.intValue());
        if (meta.get("timeoutBudgetMs") instanceof Number n) run.setTimeoutBudgetMs(n.longValue());
        if (meta.get("cacheHit") instanceof Boolean b) run.setCacheHit(b);
        if (meta.get("firstTokenAt") instanceof String s) run.setFirstTokenAt(s);
        if (meta.get("requestSentAt") instanceof String s) run.setRequestSentAt(s);
        if (meta.get("elapsedMs") instanceof Number n) run.setElapsedMs(n.longValue());
        if (meta.get("inputTokens") instanceof Number n) run.setInputTokens(n.intValue());
        if (meta.get("outputTokens") instanceof Number n) run.setOutputTokens(n.intValue());
        if (meta.get("modelName") instanceof String s) run.setModelName(s);
        if (meta.get("deadlineExceededPhase") instanceof String s) run.setDeadlineExceededPhase(s);
    }

    public static void supersedeActive(CaseAnalysisSessionDocument doc, String step) {
        String now = Instant.now().toString();
        for (NodeRunRecord run : ensureRuns(doc)) {
            if (!step.equals(run.getStep())) {
                continue;
            }
            String status = run.getStatus();
            if (STATUS_QUEUED.equals(status) || STATUS_RUNNING.equals(status)) {
                run.setStatus(STATUS_SUPERSEDED);
                run.setFinishedAt(now);
            }
        }
    }

    public static List<NodeRunRecord> activeRuns(CaseAnalysisSessionDocument doc) {
        List<NodeRunRecord> active = new ArrayList<>();
        for (NodeRunRecord run : ensureRuns(doc)) {
            if (STATUS_RUNNING.equals(run.getStatus())) {
                active.add(run);
            }
        }
        return active;
    }

    /** 回收超时仍标 RUNNING 的 nodeRun，避免进程中断后会话永久卡死。 */
    public static int reconcileStaleRuns(CaseAnalysisSessionDocument doc, Duration maxAge) {
        if (doc == null || maxAge == null) {
            return 0;
        }
        Instant cutoff = Instant.now().minus(maxAge);
        int count = 0;
        String now = Instant.now().toString();
        for (NodeRunRecord run : ensureRuns(doc)) {
            if (!STATUS_RUNNING.equals(run.getStatus()) || !stringHasText(run.getStartedAt())) {
                continue;
            }
            try {
                if (Instant.parse(run.getStartedAt()).isBefore(cutoff)) {
                    run.setStatus(STATUS_SUPERSEDED);
                    run.setFinishedAt(now);
                    run.setErrorMessage(truncateErrorMessage("stale run reconciled"));
                    count++;
                }
            } catch (RuntimeException ignored) {
                run.setStatus(STATUS_SUPERSEDED);
                run.setFinishedAt(now);
                count++;
            }
        }
        return count;
    }

    private static boolean stringHasText(String s) {
        return s != null && !s.isBlank();
    }

    /** 返回环形缓冲全部条目，newest-first。 */
    public static List<NodeRunRecord> listRuns(CaseAnalysisSessionDocument doc) {
        List<NodeRunRecord> runs = ensureRuns(doc);
        if (runs.isEmpty()) {
            return List.of();
        }
        List<NodeRunRecord> copy = new ArrayList<>(runs);
        Collections.reverse(copy);
        return copy;
    }

    private static List<NodeRunRecord> ensureRuns(CaseAnalysisSessionDocument doc) {
        if (doc.getNodeRuns() == null) {
            doc.setNodeRuns(new ArrayList<>());
        }
        return doc.getNodeRuns();
    }

    private static void trimRing(List<NodeRunRecord> runs) {
        while (runs.size() > MAX_RUNS) {
            runs.remove(0);
        }
    }

    private static java.util.Optional<NodeRunRecord> findRun(CaseAnalysisSessionDocument doc, String runId) {
        return ensureRuns(doc).stream().filter(r -> runId.equals(r.getRunId())).findFirst();
    }

    static String truncateErrorMessage(String message) {
        if (message == null) {
            return null;
        }
        if (message.length() <= MAX_ERROR_MESSAGE) {
            return message;
        }
        return message.substring(0, MAX_ERROR_MESSAGE);
    }

    /** 先统一归类，供日志、前端和后续 P11 定向修复使用。 */
    static CaseAnalysisIssueCategory categorize(String message) {
        String text = message == null ? "" : message.toLowerCase(java.util.Locale.ROOT);
        if (text.contains("超预算") || text.contains("input length") || text.contains("14000")) return CaseAnalysisIssueCategory.CONTEXT_BUDGET;
        if (text.contains("付款计划") || text.contains("关键槽位") || text.contains("事实缺失")) return CaseAnalysisIssueCategory.FACT_COMPLETENESS;
        if (text.contains("ocr") || text.contains("识别")) return CaseAnalysisIssueCategory.OCR_QUALITY;
        if (text.contains("factpack") || text.contains("材料卡")) return CaseAnalysisIssueCategory.FACT_EXTRACTION;
        if (text.contains("冲突")) return CaseAnalysisIssueCategory.FACT_CONFLICT;
        if (text.contains("检索") || text.contains("rag") || text.contains("mcp")) return CaseAnalysisIssueCategory.RETRIEVAL_QUALITY;
        if (text.contains("schema") || text.contains("json")) return CaseAnalysisIssueCategory.PROMPT_SCHEMA;
        if (text.contains("质检") || text.contains("引用")) return CaseAnalysisIssueCategory.QUALITY_GATE;
        if (text.contains("模型") || text.contains("llm")) return CaseAnalysisIssueCategory.MODEL_QUALITY;
        return CaseAnalysisIssueCategory.SYSTEM;
    }
}
