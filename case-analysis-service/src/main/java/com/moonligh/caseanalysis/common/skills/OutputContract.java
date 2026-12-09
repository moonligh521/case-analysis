package com.moonligh.caseanalysis.common.skills;

import java.util.Map;

/** 节点输出 Schema 契约。案情具体 schema 仍由 analysis 注册。 */
public record OutputContract(String nodeCode, Map<String, Object> schema) {

    public OutputContract {
        nodeCode = nodeCode == null ? "" : nodeCode;
        schema = schema == null ? Map.of() : Map.copyOf(schema);
    }
}
