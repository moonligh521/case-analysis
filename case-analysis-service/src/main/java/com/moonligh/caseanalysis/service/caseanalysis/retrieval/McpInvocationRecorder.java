package com.moonligh.caseanalysis.service.caseanalysis.retrieval;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.moonligh.caseanalysis.domain.caseanalysis.model.McpInvocationRecord;
import com.moonligh.caseanalysis.infra.pkulaw.PkuLawMcpInvocationLog;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.util.StringUtils;

/** 将 MCP 工具级事件转为可持久化、已脱敏的会话记录。 */
public final class McpInvocationRecorder {
    private static final ObjectMapper MAPPER = new ObjectMapper();
    private static final int ARG_VALUE_MAX = 120;

    private McpInvocationRecorder() {}

    public static List<McpInvocationRecord> fromEvents(
            List<PkuLawMcpInvocationLog.InvocationEvent> events, String node) {
        List<McpInvocationRecord> out = new ArrayList<>();
        if (events == null) {
            return out;
        }
        int attempt = 0;
        for (PkuLawMcpInvocationLog.InvocationEvent event : events) {
            if (event == null) {
                continue;
            }
            attempt++;
            McpInvocationRecord record = new McpInvocationRecord();
            record.setInvocationId("mcp-" + UUID.randomUUID().toString().replace("-", ""));
            record.setRetrievalRunId(event.retrievalRunId());
            record.setPlanId(event.planId());
            record.setIssueId(event.issueId());
            record.setNode(StringUtils.hasText(event.node()) ? event.node() : node);
            record.setTool(event.tool());
            record.setEndpoint(event.endpoint());
            Map<String, Object> args = redactArguments(event.arguments());
            record.setArgumentsSummary(args);
            record.setQueryChars(queryChars(args));
            record.setKeywordCount(keywordCount(args));
            record.setAttempt(attempt);
            record.setTransportStatus(event.status());
            record.setStatus(event.status());
            record.setElapsedMs(event.elapsedMs());
            record.setRawResultChars(resultChars(event.resultSummary()));
            record.setParsedCount("SUCCESS".equals(event.status()) ? 1 : 0);
            record.setAcceptedCount(0);
            record.setCreatedAt(LocalDateTime.now());
            out.add(record);
        }
        return out;
    }

    static Map<String, Object> redactArguments(String raw) {
        Map<String, Object> out = new LinkedHashMap<>();
        if (!StringUtils.hasText(raw)) {
            return out;
        }
        try {
            Map<String, Object> parsed = MAPPER.readValue(raw, new TypeReference<>() {});
            for (Map.Entry<String, Object> e : parsed.entrySet()) {
                String key = e.getKey() == null ? "" : e.getKey();
                if (sensitive(key)) {
                    continue;
                }
                Object v = e.getValue();
                if (v instanceof String s) {
                    out.put(key, preview(s));
                } else {
                    out.put(key, v);
                }
            }
        } catch (Exception ignored) {
            out.put("preview", preview(raw));
        }
        return out;
    }

    private static boolean sensitive(String key) {
        String k = key.toLowerCase();
        return k.contains("auth") || k.contains("token") || k.contains("secret") || k.contains("password");
    }

    private static String preview(String text) {
        if (!StringUtils.hasText(text)) {
            return "";
        }
        String t = text.trim().replaceAll("\\s+", " ");
        return t.length() <= ARG_VALUE_MAX ? t : t.substring(0, ARG_VALUE_MAX) + "…";
    }

    private static int queryChars(Map<String, Object> args) {
        Object text = args.getOrDefault("text", args.getOrDefault("title", args.get("Fulltext")));
        return text == null ? 0 : String.valueOf(text).length();
    }

    private static int keywordCount(Map<String, Object> args) {
        Object text = args.get("text");
        if (text == null) {
            return 0;
        }
        String t = String.valueOf(text).trim();
        return t.isEmpty() ? 0 : t.split("\\s+").length;
    }

    private static int resultChars(String summary) {
        if (!StringUtils.hasText(summary)) {
            return 0;
        }
        int idx = summary.indexOf("chars=");
        if (idx < 0) {
            return summary.length();
        }
        String rest = summary.substring(idx + 6);
        StringBuilder digits = new StringBuilder();
        for (int i = 0; i < rest.length(); i++) {
            char c = rest.charAt(i);
            if (Character.isDigit(c)) {
                digits.append(c);
            } else {
                break;
            }
        }
        return digits.isEmpty() ? summary.length() : Integer.parseInt(digits.toString());
    }
}
