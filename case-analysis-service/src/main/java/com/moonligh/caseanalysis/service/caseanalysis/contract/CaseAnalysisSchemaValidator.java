package com.moonligh.caseanalysis.service.caseanalysis.contract;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.util.List;
import java.util.Map;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/**
 * 轻量 JSON Schema 子集校验：required、type（object/array/string/number/boolean）、items、嵌套 object。
 * <p>失败抛 {@link IllegalStateException}，消息含 nodeCode 与 JSON 路径。
 */
@Component
@RequiredArgsConstructor
public class CaseAnalysisSchemaValidator {

    private final ObjectMapper objectMapper;

    /**
     * 校验 JSON 字符串；schema 为空时回落 {@link CaseAnalysisNodeContracts#outputSchema(String)}。
     */
    public void validate(String nodeCode, String json, Map<String, Object> schema) {
        Map<String, Object> effective = schema;
        if (effective == null || effective.isEmpty()) {
            effective = CaseAnalysisNodeContracts.outputSchema(nodeCode);
        }
        if (effective == null || effective.isEmpty()) {
            return;
        }
        JsonNode root;
        try {
            root = objectMapper.readTree(json);
        } catch (Exception e) {
            throw new IllegalStateException(
                    "节点 " + nodeCode + " 出参不是合法 JSON（$）：" + e.getMessage(), e);
        }
        validateNode(nodeCode, "$", root, effective);
    }

    @SuppressWarnings("unchecked")
    private void validateNode(String nodeCode, String path, JsonNode value, Map<String, Object> schema) {
        if (schema == null || schema.isEmpty()) {
            return;
        }
        Object typeObj = schema.get("type");
        String type = typeObj == null ? null : String.valueOf(typeObj);

        // 允许显式 null（如 causeId）
        if (value == null || value.isNull()) {
            return;
        }

        if (type != null) {
            switch (type) {
                case "object" -> {
                    if (!value.isObject()) {
                        fail(nodeCode, path, "期望 object，实际 " + value.getNodeType());
                    }
                    Object propsObj = schema.get("properties");
                    Map<String, Object> properties =
                            propsObj instanceof Map<?, ?> m ? (Map<String, Object>) m : Map.of();
                    Object reqObj = schema.get("required");
                    if (reqObj instanceof List<?> required) {
                        for (Object r : required) {
                            String key = String.valueOf(r);
                            if (!value.has(key)) {
                                fail(nodeCode, path + "." + key, "缺少必填字段");
                            }
                        }
                    }
                    for (Map.Entry<String, Object> e : properties.entrySet()) {
                        if (!value.has(e.getKey())) {
                            continue;
                        }
                        Object childSchema = e.getValue();
                        if (childSchema instanceof Map<?, ?> childMap) {
                            validateNode(
                                    nodeCode,
                                    path + "." + e.getKey(),
                                    value.get(e.getKey()),
                                    (Map<String, Object>) childMap);
                        }
                    }
                }
                case "array" -> {
                    if (!value.isArray()) {
                        fail(nodeCode, path, "期望 array，实际 " + value.getNodeType());
                    }
                    Object itemsObj = schema.get("items");
                    if (itemsObj instanceof Map<?, ?> itemsMap) {
                        Map<String, Object> items = (Map<String, Object>) itemsMap;
                        int i = 0;
                        for (JsonNode el : value) {
                            validateNode(nodeCode, path + "[" + i + "]", el, items);
                            i++;
                        }
                    }
                }
                case "string" -> {
                    if (!value.isTextual()) {
                        fail(nodeCode, path, "期望 string，实际 " + value.getNodeType());
                    }
                }
                case "number" -> {
                    if (!value.isNumber()) {
                        fail(nodeCode, path, "期望 number，实际 " + value.getNodeType());
                    }
                }
                case "boolean" -> {
                    if (!value.isBoolean()) {
                        fail(nodeCode, path, "期望 boolean，实际 " + value.getNodeType());
                    }
                }
                default -> {
                    // 未知 type 忽略
                }
            }
        }
    }

    private static void fail(String nodeCode, String path, String detail) {
        throw new IllegalStateException("节点 " + nodeCode + " 出参 Schema 校验失败（" + path + "）：" + detail);
    }
}
