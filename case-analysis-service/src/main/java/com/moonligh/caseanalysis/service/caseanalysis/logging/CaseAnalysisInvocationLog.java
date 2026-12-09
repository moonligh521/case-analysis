package com.moonligh.caseanalysis.service.caseanalysis.logging;

import com.moonligh.caseanalysis.infra.llmusage.LlmUsageScope;
import lombok.extern.log4j.Log4j2;
import org.springframework.util.StringUtils;

/** 案情分析：LLM / 三方 / 阶段进度统一 INFO 日志（便于 grep「案情分析 [LLM]」「案情分析 [三方]」「案情分析 [阶段]」）。 */
@Log4j2
public final class CaseAnalysisInvocationLog {

    private static final int INPUT_PREVIEW = 320;
    private static final int OUTPUT_PREVIEW = 500;

    private CaseAnalysisInvocationLog() {}

    public static String sessionId() {
        String sid = LlmUsageScope.current().sessionId();
        return StringUtils.hasText(sid) ? sid : "-";
    }

    // ---- LLM ----

    public static void llmStart(
            String nodeCode,
            String model,
            String causeCode,
            int inputChars,
            String inputPreview,
            boolean hasTools) {
        if (!log.isInfoEnabled()) {
            return;
        }
        log.info(
                "案情分析 [LLM] 调用开始 sessionId={} node={} model={} causeCode={} tools={} inputChars={} inputPreview={}",
                sessionId(),
                nullToDash(nodeCode),
                nullToDash(model),
                nullToDash(causeCode),
                hasTools,
                inputChars,
                preview(inputPreview));
    }

    public static void llmComplete(String nodeCode, long elapsedMs, int outputChars, String outputPreview) {
        if (!log.isInfoEnabled()) {
            return;
        }
        log.info(
                "案情分析 [LLM] 调用完成 sessionId={} node={} elapsedMs={} outputChars={} outputPreview={}",
                sessionId(),
                nullToDash(nodeCode),
                elapsedMs,
                outputChars,
                previewRaw(outputPreview));
    }

    public static void llmFailed(String nodeCode, long elapsedMs, Throwable error) {
        log.error(
                "案情分析 [LLM] 调用失败 sessionId={} node={} elapsedMs={} error={}",
                sessionId(),
                nullToDash(nodeCode),
                elapsedMs,
                error == null ? "unknown" : error.getMessage(),
                error);
    }

    // ---- 三方 ----

    public static void thirdPartyStart(String kind, String params) {
        if (!log.isInfoEnabled()) {
            return;
        }
        log.info(
                "案情分析 [三方] 调用开始 sessionId={} kind={} params={}",
                sessionId(),
                nullToDash(kind),
                preview(params));
    }

    public static void thirdPartyComplete(String kind, long elapsedMs, String resultSummary) {
        if (!log.isInfoEnabled()) {
            return;
        }
        log.info(
                "案情分析 [三方] 调用完成 sessionId={} kind={} elapsedMs={} result={}",
                sessionId(),
                nullToDash(kind),
                elapsedMs,
                resultSummary == null ? "" : resultSummary);
    }

    public static void thirdPartyFailed(String kind, long elapsedMs, Throwable error) {
        log.warn(
                "案情分析 [三方] 调用失败 sessionId={} kind={} elapsedMs={} error={}",
                sessionId(),
                nullToDash(kind),
                elapsedMs,
                error == null ? "unknown" : error.getMessage());
    }

    // ---- 阶段 ----

    public static void stage(String step, String action, String detail) {
        if (!log.isInfoEnabled()) {
            return;
        }
        log.info(
                "案情分析 [阶段] sessionId={} step={} action={} detail={}",
                sessionId(),
                nullToDash(step),
                nullToDash(action),
                preview(detail));
    }

    public static void stageWithSession(String sessionId, String step, String action, String detail) {
        if (!log.isInfoEnabled()) {
            return;
        }
        log.info(
                "案情分析 [阶段] sessionId={} step={} action={} detail={}",
                StringUtils.hasText(sessionId) ? sessionId : "-",
                nullToDash(step),
                nullToDash(action),
                preview(detail));
    }

    // ---- helpers ----

    public static String preview(String text) {
        if (!StringUtils.hasText(text)) {
            return "";
        }
        String t = text.trim().replaceAll("\\s+", " ");
        if (t.length() <= INPUT_PREVIEW) {
            return t;
        }
        return t.substring(0, INPUT_PREVIEW) + "…(" + t.length() + "字)";
    }

    public static String previewRaw(String text) {
        if (!StringUtils.hasText(text)) {
            return "";
        }
        String t = text.trim().replaceAll("\\s+", " ");
        if (t.length() <= OUTPUT_PREVIEW) {
            return t;
        }
        return t.substring(0, OUTPUT_PREVIEW) + "…(" + t.length() + "字)";
    }

    private static String nullToDash(String v) {
        return StringUtils.hasText(v) ? v : "-";
    }
}
