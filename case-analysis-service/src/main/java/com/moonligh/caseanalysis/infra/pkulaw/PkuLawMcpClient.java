package com.moonligh.caseanalysis.infra.pkulaw;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicLong;
import java.util.concurrent.atomic.AtomicReference;
import lombok.RequiredArgsConstructor;
import lombok.extern.log4j.Log4j2;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

/**
 * 北大法宝 Streamable HTTP MCP 客户端（initialize → tools/call）。
 * <p>三个账号：失败先同账号重试 1 次，再切下一账号再重试 1 次；成功后粘滞该账号。
 */
@Log4j2
@Component
@RequiredArgsConstructor
public class PkuLawMcpClient {

    private final PkuLawProperties properties;
    private final ObjectMapper objectMapper;
    private final AtomicLong idSeq = new AtomicLong(1);
    /** 仅进程内短暂复用；key 包含 endpoint 与授权账号，绝不跨账号共享。 */
    private final Map<String, PooledSession> sessionPool = new ConcurrentHashMap<>();
    /** 鉴权失败后粘滞到可用账号，避免每次请求都先撞失效主账号。 */
    private final AtomicReference<String> stickyAuth = new AtomicReference<>();

    private final HttpClient httpClient = HttpClient.newBuilder()
            .connectTimeout(Duration.ofSeconds(10))
            .followRedirects(HttpClient.Redirect.NORMAL)
            .build();

    /**
     * 调用指定 MCP 端点上的工具，返回 result 节点（可能为 content 数组）。
     */
    public JsonNode callTool(String endpointUrl, String toolName, Map<String, Object> arguments) {
        if (!properties.isEnabled()) {
            throw new IllegalStateException("北大法宝 MCP 未启用");
        }
        if (!StringUtils.hasText(endpointUrl)) {
            throw new IllegalArgumentException("MCP endpoint 为空");
        }
        if (!StringUtils.hasText(toolName)) {
            throw new IllegalArgumentException("toolName 为空");
        }
        List<String> candidates = authorizationCandidates();
        return PkuLawAuthFailover.call(candidates, (auth, attemptNo) ->
                callToolWithAuth(endpointUrl, toolName, arguments, auth));
    }

    private JsonNode callToolWithAuth(
            String endpointUrl, String toolName, Map<String, Object> arguments, String auth) {
        long t0 = System.currentTimeMillis();
        long seq = PkuLawMcpInvocationLog.callStart(objectMapper, endpointUrl, toolName, arguments);
        String poolKey = endpointUrl + '\u0000' + auth;
        Session session = acquireSession(poolKey, endpointUrl, auth);
        try {
            ObjectNode params = objectMapper.createObjectNode();
            params.put("name", toolName);
            params.set("arguments", objectMapper.valueToTree(arguments == null ? Map.of() : arguments));
            JsonNode resp = postRpc(endpointUrl, auth, session.sessionId(), "tools/call", params);
            if (resp.has("error") && !resp.get("error").isNull()) {
                throw new IllegalStateException("MCP tools/call 错误: " + resp.get("error"));
            }
            JsonNode result = resp.path("result");
            String hint = summarizeResult(result);
            PkuLawMcpInvocationLog.callComplete(seq, toolName, System.currentTimeMillis() - t0, hint);
            stickyAuth.set(auth);
            return result;
        } catch (RuntimeException e) {
            PkuLawMcpInvocationLog.callFailed(seq, toolName, System.currentTimeMillis() - t0, e);
            invalidateSession(poolKey, endpointUrl, auth, session);
            throw e;
        } finally {
            if (!properties.isSessionReuseEnabled()) {
                closeSessionQuietly(endpointUrl, auth, session.sessionId());
            }
        }
    }

    private List<String> authorizationCandidates() {
        List<String> chain = properties.authorizationChain();
        Set<String> ordered = new LinkedHashSet<>();
        String sticky = stickyAuth.get();
        if (StringUtils.hasText(sticky) && chain.contains(sticky)) {
            ordered.add(sticky);
        }
        ordered.addAll(chain);
        return new ArrayList<>(ordered);
    }

    private Session acquireSession(String poolKey, String endpointUrl, String auth) {
        if (!properties.isSessionReuseEnabled()) {
            return initialize(endpointUrl, auth);
        }
        long now = System.currentTimeMillis();
        PooledSession pooled = sessionPool.compute(poolKey, (key, current) -> {
            if (current != null && current.expiresAtMs() > now) {
                return current;
            }
            if (current != null) {
                closeSessionQuietly(endpointUrl, auth, current.session().sessionId());
            }
            Session created = initialize(endpointUrl, auth);
            // 服务端未下发 sessionId 时保持旧的单次调用语义，不能缓存空会话。
            long ttlMs = Math.max(10, properties.getSessionReuseTtlSeconds()) * 1000L;
            long expiresAt = StringUtils.hasText(created.sessionId()) ? now + ttlMs : now;
            return new PooledSession(created, expiresAt);
        });
        return pooled.session();
    }

    private void invalidateSession(String poolKey, String endpointUrl, String auth, Session session) {
        if (properties.isSessionReuseEnabled()) {
            sessionPool.remove(poolKey);
        }
        closeSessionQuietly(endpointUrl, auth, session.sessionId());
    }

    private static String summarizeResult(JsonNode result) {
        String raw = extractTextContent(result);
        if (!StringUtils.hasText(raw)) {
            return "empty";
        }
        String t = raw.trim();
        if (t.length() <= 120) {
            return "chars=" + t.length() + " preview=" + t;
        }
        return "chars=" + t.length() + " preview=" + t.substring(0, 120) + "…";
    }

    private Session initialize(String endpointUrl, String auth) {
        ObjectNode params = objectMapper.createObjectNode();
        params.put("protocolVersion", properties.getProtocolVersion());
        params.set("capabilities", objectMapper.createObjectNode());
        ObjectNode clientInfo = objectMapper.createObjectNode();
        clientInfo.put("name", "law-legal-ai");
        clientInfo.put("version", "1.5");
        params.set("clientInfo", clientInfo);

        HttpResponse<String> httpResp = postRaw(endpointUrl, auth, null, rpc("initialize", params));
        String sessionId = httpResp.headers().firstValue("Mcp-Session-Id").orElse(null);
        JsonNode body = parseBody(httpResp.body());
        if (body.has("error") && !body.get("error").isNull()) {
            throw new IllegalStateException("MCP initialize 失败: " + body.get("error"));
        }
        // initialized notification
        postRaw(endpointUrl, auth, sessionId, notification("notifications/initialized", objectMapper.createObjectNode()));
        return new Session(sessionId);
    }

    private JsonNode postRpc(String endpointUrl, String auth, String sessionId, String method, JsonNode params) {
        HttpResponse<String> httpResp = postRaw(endpointUrl, auth, sessionId, rpc(method, params));
        return parseBody(httpResp.body());
    }

    private HttpResponse<String> postRaw(String endpointUrl, String auth, String sessionId, String body) {
        try {
            HttpRequest.Builder b = HttpRequest.newBuilder()
                    .uri(URI.create(endpointUrl))
                    .timeout(Duration.ofMillis(Math.max(1000, properties.getReadTimeoutMs())))
                    .header("Authorization", auth)
                    .header("Content-Type", "application/json")
                    .header("Accept", "application/json, text/event-stream")
                    .POST(HttpRequest.BodyPublishers.ofString(body));
            if (StringUtils.hasText(sessionId)) {
                b.header("Mcp-Session-Id", sessionId);
            }
            HttpResponse<String> resp = httpClient.send(b.build(), HttpResponse.BodyHandlers.ofString());
            int code = resp.statusCode();
            if (code < 200 || code >= 300) {
                String snippet = resp.body() == null ? "" : resp.body();
                if (snippet.length() > 300) {
                    snippet = snippet.substring(0, 300);
                }
                throw new IllegalStateException("MCP HTTP " + code + (snippet.isBlank() ? "" : ": " + snippet));
            }
            return resp;
        } catch (IllegalStateException e) {
            throw e;
        } catch (Exception e) {
            throw new IllegalStateException("MCP 请求失败: " + e.getMessage(), e);
        }
    }

    private void closeSessionQuietly(String endpointUrl, String auth, String sessionId) {
        if (!StringUtils.hasText(sessionId)) {
            return;
        }
        try {
            HttpRequest req = HttpRequest.newBuilder()
                    .uri(URI.create(endpointUrl))
                    .timeout(Duration.ofSeconds(5))
                    .header("Authorization", auth)
                    .header("Mcp-Session-Id", sessionId)
                    .DELETE()
                    .build();
            httpClient.send(req, HttpResponse.BodyHandlers.discarding());
        } catch (Exception ignored) {
            // ignore
        }
    }

    private String rpc(String method, JsonNode params) {
        try {
            ObjectNode root = objectMapper.createObjectNode();
            root.put("jsonrpc", "2.0");
            root.put("id", idSeq.getAndIncrement());
            root.put("method", method);
            root.set("params", params == null ? objectMapper.createObjectNode() : params);
            return objectMapper.writeValueAsString(root);
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }

    private String notification(String method, JsonNode params) {
        try {
            ObjectNode root = objectMapper.createObjectNode();
            root.put("jsonrpc", "2.0");
            root.put("method", method);
            root.set("params", params == null ? objectMapper.createObjectNode() : params);
            return objectMapper.writeValueAsString(root);
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }

    private JsonNode parseBody(String raw) {
        if (!StringUtils.hasText(raw)) {
            return objectMapper.createObjectNode();
        }
        String trimmed = raw.trim();
        try {
            if (trimmed.startsWith("{") || trimmed.startsWith("[")) {
                return objectMapper.readTree(trimmed);
            }
            // SSE: data: {...}
            List<String> dataBlocks = new ArrayList<>();
            for (String line : trimmed.split("\n")) {
                String l = line.trim();
                if (l.startsWith("data:")) {
                    dataBlocks.add(l.substring(5).trim());
                }
            }
            if (!dataBlocks.isEmpty()) {
                // 取最后一个 JSON 对象（通常是最终 response）
                for (int i = dataBlocks.size() - 1; i >= 0; i--) {
                    String d = dataBlocks.get(i);
                    if (d.startsWith("{")) {
                        return objectMapper.readTree(d);
                    }
                }
            }
            return objectMapper.createObjectNode();
        } catch (Exception e) {
            log.warn("解析 MCP 响应失败: {}", e.getMessage());
            return objectMapper.createObjectNode();
        }
    }

    /**
     * 从 tools/call result 中抽出文本/JSON 内容。
     */
    public static String extractTextContent(JsonNode result) {
        if (result == null || result.isMissingNode() || result.isNull()) {
            return "";
        }
        if (result.isTextual()) {
            return result.asText();
        }
        JsonNode content = result.get("content");
        if (content != null && content.isArray()) {
            StringBuilder sb = new StringBuilder();
            for (JsonNode c : content) {
                if ("text".equals(c.path("type").asText()) || c.has("text")) {
                    if (sb.length() > 0) {
                        sb.append('\n');
                    }
                    sb.append(c.path("text").asText(""));
                }
            }
            return sb.toString();
        }
        if (result.has("structuredContent")) {
            return result.get("structuredContent").toString();
        }
        return result.toString();
    }

    private record Session(String sessionId) {
    }

    private record PooledSession(Session session, long expiresAtMs) {
    }
}
