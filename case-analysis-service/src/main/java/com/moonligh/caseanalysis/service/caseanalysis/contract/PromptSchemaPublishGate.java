package com.moonligh.caseanalysis.service.caseanalysis.contract;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Set;

/**
 * 发布前字段集比对：outputReq 示例 JSON、库内 schema、{@link CaseAnalysisNodeContracts} 必须同集。
 */
public final class PromptSchemaPublishGate {

    private static final ObjectMapper MAPPER = new ObjectMapper();

    private PromptSchemaPublishGate() {
    }

    public static void rejectIfMisaligned(String nodeCode, String outputReqJson, Map<String, Object> dbSchema) {
        Set<String> reqKeys = topLevelKeys(outputReqJson);
        Set<String> dbKeys = schemaPropertyKeys(dbSchema);
        Set<String> contractKeys = CaseAnalysisNodeContracts.propertyKeys(nodeCode);
        if (!reqKeys.equals(dbKeys) || !dbKeys.equals(contractKeys)) {
            throw new IllegalStateException("节点 " + nodeCode + " 字段集不一致：outputReq=" + reqKeys
                    + " dbSchema=" + dbKeys + " contracts=" + contractKeys);
        }
        Set<String> derived = CaseAnalysisNodeContracts.derivedKeys(nodeCode);
        Set<String> required = new LinkedHashSet<>(CaseAnalysisNodeContracts.requiredKeys(nodeCode));
        required.retainAll(derived);
        if (!required.isEmpty()) {
            throw new IllegalStateException("节点 " + nodeCode + " 把派生字段标成 required：" + required);
        }
    }

    static Set<String> topLevelKeys(String json) {
        if (json == null || json.isBlank()) {
            return Set.of();
        }
        try {
            JsonNode root = MAPPER.readTree(json);
            Set<String> keys = new LinkedHashSet<>();
            root.fieldNames().forEachRemaining(keys::add);
            return keys;
        } catch (Exception e) {
            throw new IllegalArgumentException("outputReq 不是合法 JSON：" + e.getMessage(), e);
        }
    }

    @SuppressWarnings("unchecked")
    static Set<String> schemaPropertyKeys(Map<String, Object> schema) {
        if (schema == null) {
            return Set.of();
        }
        Object props = schema.get("properties");
        if (!(props instanceof Map<?, ?> map)) {
            return Set.of();
        }
        Set<String> keys = new LinkedHashSet<>();
        for (Object key : map.keySet()) {
            keys.add(String.valueOf(key));
        }
        return keys;
    }
}
