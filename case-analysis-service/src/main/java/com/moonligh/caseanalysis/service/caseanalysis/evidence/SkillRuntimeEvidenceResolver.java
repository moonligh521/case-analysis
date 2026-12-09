package com.moonligh.caseanalysis.service.caseanalysis.evidence;

import java.util.ArrayList;
import java.util.List;
import java.util.LinkedHashMap;
import java.util.Map;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;
import org.springframework.web.client.RestClient;

/**
 * Skills 实际调用适配器。仅在明确配置运行时 URL 且 enabled=true 时发请求；
 * 运行时响应必须返回 items[{skillName,sourceId,locator,quote,score}]，否则不产生 Trace。
 */
@Component
@ConditionalOnProperty(prefix = "legal-ai.skills", name = "enabled", havingValue = "true")
public class SkillRuntimeEvidenceResolver implements EvidenceResolver {
    private final SkillRuntimeProperties properties;

    public SkillRuntimeEvidenceResolver(SkillRuntimeProperties properties) { this.properties = properties; }

    @Override public String toolType() { return "SKILL"; }

    @Override @SuppressWarnings("unchecked")
    public List<ToolEvidence> resolve(EvidenceRequest request) {
        if (request == null || !StringUtils.hasText(properties.getEvidenceUrl()) || !StringUtils.hasText(request.getQuery())) return List.of();
        try {
            RestClient.RequestBodySpec call = RestClient.create().post().uri(properties.getEvidenceUrl())
                    .contentType(MediaType.APPLICATION_JSON);
            if (StringUtils.hasText(properties.getAuthorization())) call.header(HttpHeaders.AUTHORIZATION, properties.getAuthorization());
            Map<String, Object> payload = new LinkedHashMap<>();
            payload.put("sessionId", request.getSessionId()); payload.put("nodeCode", request.getNodeCode());
            payload.put("query", request.getQuery()); payload.put("factIds", request.getFactIds() == null ? List.of() : request.getFactIds());
            payload.put("limit", request.getLimit());
            Map<String, Object> response = call.body(payload)
                    .retrieve().body(Map.class);
            Object rawItems = response == null ? null : response.get("items");
            if (!(rawItems instanceof List<?> items)) return List.of();
            List<ToolEvidence> out = new ArrayList<>();
            for (Object raw : items) {
                if (!(raw instanceof Map<?, ?> item)) continue;
                String sourceId = text(item.get("sourceId"));
                if (!StringUtils.hasText(sourceId)) continue;
                out.add(ToolEvidence.builder().traceId(request.getTraceId()).nodeCode(request.getNodeCode())
                        .toolType(toolType()).toolName(defaultValue(text(item.get("skillName")), "skill-runtime"))
                        .sourceId("skill:" + sourceId).locator(text(item.get("locator"))).quote(clip(text(item.get("quote"))))
                        .factIds(request.getFactIds() == null ? List.of() : request.getFactIds())
                        .score(number(item.get("score"))).build());
                if (out.size() >= Math.max(1, request.getLimit())) break;
            }
            return out;
        } catch (Exception ignored) {
            // 不把工具网络错误伪装为调用成功；P11/日志将只看到真实返回的证据。
            return List.of();
        }
    }

    private static String text(Object value) { return value == null ? "" : String.valueOf(value).trim(); }
    private static String defaultValue(String value, String fallback) { return StringUtils.hasText(value) ? value : fallback; }
    private static String clip(String value) { return value.length() <= 500 ? value : value.substring(0, 500); }
    private static Double number(Object value) { return value instanceof Number n ? n.doubleValue() : null; }
}
