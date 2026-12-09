package com.moonligh.caseanalysis.infra.pkulaw;

import org.springframework.util.StringUtils;

/**
 * 法规/案例检索数据源归一化。
 * <p>配置可用别名（大小写不敏感）：
 * <ul>
 *   <li>{@code self} / {@code local} / {@code rag} / {@code milvus} → 自建向量库</li>
 *   <li>{@code mcp} / {@code pkulaw} / {@code pku} → 北大法宝 MCP</li>
 *   <li>{@code hybrid} / {@code auto} → MCP 优先，空结果回落自建</li>
 * </ul>
 */
public final class RetrievalSourceMode {

    public static final String SELF = "milvus";
    public static final String MCP = "pkulaw";
    public static final String HYBRID = "hybrid";

    private RetrievalSourceMode() {}

    /**
     * @param raw 配置原文，空则默认 MCP
     * @return milvus | pkulaw | hybrid
     */
    public static String normalize(String raw) {
        if (!StringUtils.hasText(raw)) {
            return MCP;
        }
        String v = raw.trim().toLowerCase();
        return switch (v) {
            case "self", "local", "rag", "milvus", "vector", "自建" -> SELF;
            case "mcp", "pkulaw", "pku", "法宝" -> MCP;
            case "hybrid", "auto", "混合" -> HYBRID;
            default -> v;
        };
    }

    public static boolean isSelf(String normalized) {
        return SELF.equals(normalize(normalized));
    }

    public static boolean isMcp(String normalized) {
        return MCP.equals(normalize(normalized));
    }

    public static boolean isHybrid(String normalized) {
        return HYBRID.equals(normalize(normalized));
    }
}
