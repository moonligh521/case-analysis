package com.moonligh.caseanalysis.infra.dashscope;

import org.springframework.util.StringUtils;

/**
 * 提供商默认凭证 + 模型覆盖 + yml 兜底；按协议生成对话 Base URL。
 */
public final class ModelEndpointResolver {

    public static final String PROTOCOL_DASHSCOPE = "dashscope";
    public static final String PROTOCOL_OPENAI_COMPATIBLE = "openai_compatible";

    private ModelEndpointResolver() {}

    public record Inputs(
            String protocol,
            String providerApiKey,
            String providerApiEndpoint,
            String providerCompatibleBaseUrl,
            String providerWorkspaceId,
            String modelApiKey,
            String modelApiEndpoint,
            String ymlApiKey,
            String ymlBaseUrl,
            String ymlCompatibleBaseUrl,
            String ymlWorkspaceId) {}

    public record Endpoint(
            String protocol,
            String apiKey,
            String baseUrl,
            String compatibleBaseUrl,
            String workspaceId,
            String chatBaseUrl,
            boolean fromDb) {

        public boolean dashscope() {
            return !PROTOCOL_OPENAI_COMPATIBLE.equalsIgnoreCase(protocol == null ? "" : protocol.trim());
        }
    }

    public static Endpoint resolve(Inputs in) {
        if (in == null) {
            return empty();
        }
        String protocol = normalizeProtocol(in.protocol());
        boolean openai = PROTOCOL_OPENAI_COMPATIBLE.equals(protocol);
        String apiKey = firstNonBlank(in.modelApiKey(), in.providerApiKey(), in.ymlApiKey());
        boolean fromDb = StringUtils.hasText(in.modelApiKey()) || StringUtils.hasText(in.providerApiKey());
        String endpointRaw = firstNonBlank(in.modelApiEndpoint(), in.providerApiEndpoint(), in.ymlBaseUrl());
        boolean endpointOverridden = StringUtils.hasText(in.modelApiEndpoint());

        if (openai) {
            String base = normalizeOpenaiBaseUrl(endpointRaw);
            return new Endpoint(protocol, apiKey, base, "", "", base, fromDb);
        }

        String base = normalizeNativeBaseUrl(endpointRaw);
        String compatible;
        if (endpointOverridden) {
            compatible = defaultCompatibleFromNative(base);
        } else {
            compatible = firstNonBlank(
                    normalizeCompatibleBaseUrl(in.providerCompatibleBaseUrl()),
                    normalizeCompatibleBaseUrl(in.ymlCompatibleBaseUrl()),
                    defaultCompatibleFromNative(base));
        }
        String workspace = firstNonBlank(in.providerWorkspaceId(), in.ymlWorkspaceId());
        return new Endpoint(protocol, apiKey, base, compatible, workspace, compatible, fromDb);
    }

    public static String normalizeProtocol(String raw) {
        String p = raw == null ? "" : raw.trim().toLowerCase();
        if (PROTOCOL_OPENAI_COMPATIBLE.equals(p) || "openai".equals(p) || "openai-compatible".equals(p)) {
            return PROTOCOL_OPENAI_COMPATIBLE;
        }
        return PROTOCOL_DASHSCOPE;
    }

    public static String normalizeNativeBaseUrl(String raw) {
        if (!StringUtils.hasText(raw)) {
            return "";
        }
        String u = raw.trim().replaceAll("/+$", "");
        String lower = u.toLowerCase();
        if (lower.contains("/compatible-mode")) {
            int i = lower.indexOf("/compatible-mode");
            u = u.substring(0, i).replaceAll("/+$", "");
            lower = u.toLowerCase();
        }
        if (lower.endsWith("/api/v1")) {
            u = u.substring(0, u.length() - "/api/v1".length()).replaceAll("/+$", "");
        }
        if (!u.startsWith("http://") && !u.startsWith("https://")) {
            u = "https://" + u;
        }
        return u;
    }

    public static String normalizeCompatibleBaseUrl(String raw) {
        if (!StringUtils.hasText(raw)) {
            return "";
        }
        String u = raw.trim().replaceAll("/+$", "");
        if (!u.startsWith("http://") && !u.startsWith("https://")) {
            u = "https://" + u;
        }
        String lower = u.toLowerCase();
        if (lower.endsWith("/v1")) {
            u = u.substring(0, u.length() - 3).replaceAll("/+$", "");
            lower = u.toLowerCase();
        }
        if (!lower.contains("/compatible-mode")) {
            u = u.replaceAll("/+$", "") + "/compatible-mode";
        } else {
            int i = lower.indexOf("/compatible-mode");
            u = u.substring(0, i + "/compatible-mode".length());
        }
        return u;
    }

    public static String normalizeOpenaiBaseUrl(String raw) {
        if (!StringUtils.hasText(raw)) {
            return "";
        }
        String u = raw.trim().replaceAll("/+$", "");
        if (!u.startsWith("http://") && !u.startsWith("https://")) {
            u = "https://" + u;
        }
        String lower = u.toLowerCase();
        if (lower.endsWith("/v1")) {
            u = u.substring(0, u.length() - 3).replaceAll("/+$", "");
        }
        return u;
    }

    public static String defaultCompatibleFromNative(String nativeBase) {
        String n = normalizeNativeBaseUrl(nativeBase);
        return StringUtils.hasText(n) ? n + "/compatible-mode" : "";
    }

    public static String firstNonBlank(String... values) {
        if (values == null) {
            return "";
        }
        for (String v : values) {
            if (StringUtils.hasText(v)) {
                return v.trim();
            }
        }
        return "";
    }

    private static Endpoint empty() {
        return new Endpoint(PROTOCOL_DASHSCOPE, "", "", "", "", "", false);
    }
}
