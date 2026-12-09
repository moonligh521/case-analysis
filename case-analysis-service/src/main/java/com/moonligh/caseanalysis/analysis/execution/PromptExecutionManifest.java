package com.moonligh.caseanalysis.analysis.execution;

import java.time.Instant;
import java.util.List;

/** 一次节点执行冻结的 Prompt/模型/工具清单。重试复用；新 next-step action 才重新解析。 */
public record PromptExecutionManifest(
        String manifestHash,
        String nodeCode,
        String p00Version,
        String nodePromptVersion,
        List<String> overlayIds,
        String schemaHash,
        String modelPolicyHash,
        String toolPolicyHash,
        String routeResult,
        String modelName,
        Instant resolvedAt) {}
