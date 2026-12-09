package com.moonligh.caseanalysis.infra.pkulaw;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.moonligh.caseanalysis.infra.llmusage.LlmUsageScope;
import java.util.LinkedHashMap;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;
import lombok.extern.log4j.Log4j2;
import org.springframework.util.StringUtils;

/** 北大法宝 MCP 每次 tools/call 的入参/出参 INFO 日志（grep「北大法宝 [MCP]」）。 */
@Log4j2
public final class PkuLawMcpInvocationLog {

    private static final AtomicLong GLOBAL_SEQ = new AtomicLong(0);
    private static final int TEXT_PREVIEW = 600;

    /** 同一业务检索（如 legalRetrieval 一次）内的 MCP 调用计数；子线程共享。 */
    private static final InheritableThreadLocal<AtomicInteger> BATCH_COUNT =
            new InheritableThreadLocal<>() {
                @Override
                protected AtomicInteger initialValue() {
                    return new AtomicInteger(0);
                }
            };
    private static final InheritableThreadLocal<List<InvocationEvent>> EVENTS =
            new InheritableThreadLocal<>() {
                @Override
                protected List<InvocationEvent> initialValue() {
                    return new CopyOnWriteArrayList<>();
                }
            };
    private static final InheritableThreadLocal<Map<Long, InvocationEvent>> PENDING =
            new InheritableThreadLocal<>() {
                @Override
                protected Map<Long, InvocationEvent> initialValue() {
                    return new java.util.concurrent.ConcurrentHashMap<>();
                }
            };
    private static final InheritableThreadLocal<CallScope> SCOPE = new InheritableThreadLocal<>();

    private PkuLawMcpInvocationLog() {}

    public static void beginBatch() {
        BATCH_COUNT.set(new AtomicInteger(0));
        EVENTS.set(new CopyOnWriteArrayList<>());
            PENDING.set(new java.util.concurrent.ConcurrentHashMap<>());
    }

    public static void bind(String retrievalRunId, String planId, String issueId, String node) {
        SCOPE.set(new CallScope(retrievalRunId, planId, issueId, node));
    }

    public static void clear() {
        SCOPE.remove();
    }

    public static int endBatch() {
        int n = BATCH_COUNT.get() == null ? 0 : BATCH_COUNT.get().get();
        BATCH_COUNT.remove();
        return n;
    }

    /** 取走当前线程的工具级事件；异步检索线程应在任务结束前自行归集。 */
    public static List<InvocationEvent> drainEvents() {
        List<InvocationEvent> out = new ArrayList<>(EVENTS.get());
        EVENTS.remove();
        PENDING.remove();
        return out;
    }

    static long callStart(ObjectMapper mapper, String endpointUrl, String toolName, Map<String, Object> arguments) {
        long seq = GLOBAL_SEQ.incrementAndGet();
        BATCH_COUNT.get().incrementAndGet();
        CallScope scope = SCOPE.get();
        InvocationEvent event = new InvocationEvent(
                seq,
                shortenEndpoint(endpointUrl),
                nullToDash(toolName),
                formatArguments(mapper, arguments),
                0L,
                "STARTED",
                "",
                scope == null ? null : scope.retrievalRunId(),
                scope == null ? null : scope.planId(),
                scope == null ? null : scope.issueId(),
                scope == null ? null : scope.node());
        PENDING.get().put(seq, event);
        if (!log.isInfoEnabled()) {
            return seq;
        }
        String sessionId = LlmUsageScope.current().sessionId();
        log.info(
                "北大法宝 [MCP] 调用开始 #{} batchCall={} sessionId={} tool={} endpoint={} arguments={}",
                seq,
                BATCH_COUNT.get() == null ? 0 : BATCH_COUNT.get().get(),
                StringUtils.hasText(sessionId) ? sessionId : "-",
                nullToDash(toolName),
                shortenEndpoint(endpointUrl),
                formatArguments(mapper, arguments));
        return seq;
    }

    static void callComplete(long seq, String toolName, long elapsedMs, String resultHint) {
        completeEvent(seq, elapsedMs, "SUCCESS", resultHint);
        if (!log.isInfoEnabled()) {
            return;
        }
        log.info(
                "北大法宝 [MCP] 调用完成 #{} tool={} elapsedMs={} result={}",
                seq,
                nullToDash(toolName),
                elapsedMs,
                resultHint == null ? "" : resultHint);
    }

    static void callFailed(long seq, String toolName, long elapsedMs, Throwable error) {
        completeEvent(seq, elapsedMs, "FAILED", error == null ? "unknown" : error.getMessage());
        log.warn(
                "北大法宝 [MCP] 调用失败 #{} tool={} elapsedMs={} error={}",
                seq,
                nullToDash(toolName),
                elapsedMs,
                error == null ? "unknown" : error.getMessage());
    }

    private static void completeEvent(long seq, long elapsedMs, String status, String result) {
        InvocationEvent started = PENDING.get().remove(seq);
        if (started != null)         EVENTS.get().add(new InvocationEvent(
                started.sequence(), started.endpoint(), started.tool(), started.arguments(), elapsedMs, status,
                result == null ? "" : result, started.retrievalRunId(), started.planId(), started.issueId(),
                started.node()));
    }

    public record InvocationEvent(long sequence, String endpoint, String tool, String arguments,
                                  long elapsedMs, String status, String resultSummary,
                                  String retrievalRunId, String planId, String issueId, String node) {}

    public record CallScope(String retrievalRunId, String planId, String issueId, String node) {}

    private static String formatArguments(ObjectMapper mapper, Map<String, Object> arguments) {
        if (arguments == null || arguments.isEmpty()) {
            return "{}";
        }
        Map<String, Object> safe = new LinkedHashMap<>();
        for (Map.Entry<String, Object> e : arguments.entrySet()) {
            Object v = e.getValue();
            if (v instanceof String s) {
                safe.put(e.getKey(), previewText(s));
            } else {
                safe.put(e.getKey(), v);
            }
        }
        try {
            return mapper.writeValueAsString(safe);
        } catch (JsonProcessingException ex) {
            return safe.toString();
        }
    }

    private static String previewText(String text) {
        if (!StringUtils.hasText(text)) {
            return "";
        }
        String t = text.trim().replaceAll("\\s+", " ");
        if (t.length() <= TEXT_PREVIEW) {
            return t;
        }
        return t.substring(0, TEXT_PREVIEW) + "…(" + t.length() + "字)";
    }

    private static String shortenEndpoint(String url) {
        if (!StringUtils.hasText(url)) {
            return "-";
        }
        String u = url.trim();
        int slash = u.lastIndexOf('/');
        if (slash >= 0 && slash < u.length() - 1) {
            return u.substring(slash + 1);
        }
        return u;
    }

    private static String nullToDash(String v) {
        return StringUtils.hasText(v) ? v : "-";
    }
}
