package com.moonligh.caseanalysis.service.caseanalysis.context;

import java.util.LinkedHashMap;
import java.util.Map;
import lombok.Value;

/**
 * 节点可调用上下文。payload 是给模型的最小证据切片；manifest 用于审计本次选择，
 * 两者均不得包含 OCR 全文或完整知识图谱。
 */
@Value
public class CompiledNodeContext {
    String payloadJson;
    Map<String, Object> manifest;

    public CompiledNodeContext(String payloadJson, Map<String, Object> manifest) {
        this.payloadJson = payloadJson;
        this.manifest = manifest == null ? Map.of() : new LinkedHashMap<>(manifest);
    }
}
