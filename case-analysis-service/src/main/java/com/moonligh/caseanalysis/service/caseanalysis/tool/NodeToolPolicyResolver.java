package com.moonligh.caseanalysis.service.caseanalysis.tool;

import org.springframework.stereotype.Component;

/**
 * 服务端节点工具授权。Prompt 说明不构成权限。
 * 无当前节点时默认拒绝；仅显式 test-only 夹具可放行未绑定节点。
 */
@Component
public class NodeToolPolicyResolver {

    public enum Tool {
        RETRIEVAL,
        OCR,
        REPAIR
    }

    private final boolean allowUnscoped;

    public NodeToolPolicyResolver() {
        this(false);
    }

    public NodeToolPolicyResolver(boolean allowUnscoped) {
        this.allowUnscoped = allowUnscoped;
    }

    /** 仅测试夹具：无节点上下文时放行。生产必须使用无参构造。 */
    public static NodeToolPolicyResolver testOnlyUnscoped() {
        return new NodeToolPolicyResolver(true);
    }

    public boolean allows(String nodeCode, Tool tool) {
        if (tool == null) {
            return false;
        }
        if (nodeCode == null || nodeCode.isBlank()) {
            return allowUnscoped;
        }
        String node = nodeCode.trim().toUpperCase();
        if (node.startsWith("ANALYSIS_")) {
            node = node.substring("ANALYSIS_".length());
        }
        return switch (tool) {
            case OCR -> "P01".equals(node);
            case RETRIEVAL -> "P04".equals(node) || "P07".equals(node) || "QUERY_PLAN".equals(node);
            case REPAIR -> false;
        };
    }

    public void require(String nodeCode, Tool tool) {
        if (!allows(nodeCode, tool)) {
            throw new ToolPolicyViolationException(nodeCode, tool);
        }
    }

    public void requireRetrieval(String nodeCode) {
        require(nodeCode, Tool.RETRIEVAL);
    }
}
