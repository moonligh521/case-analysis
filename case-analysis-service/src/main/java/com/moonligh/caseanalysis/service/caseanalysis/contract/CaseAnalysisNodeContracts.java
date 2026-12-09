package com.moonligh.caseanalysis.service.caseanalysis.contract;

import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 案情分析节点默认 inputKeys / outputSchema（JSON Schema 子集）。
 * <p>DB 节点未配置 outputSchema 时由 Catalog / Validator 回落至此。
 */
public final class CaseAnalysisNodeContracts {

    private CaseAnalysisNodeContracts() {
    }

    /** 节点默认 inputKeys；未知节点返回空列表。 */
    public static List<String> inputKeys(String nodeCode) {
        NodeContract c = contract(nodeCode);
        return c == null ? List.of() : c.inputKeys();
    }

    /** 节点默认 outputSchema；未知节点返回 null。 */
    public static Map<String, Object> outputSchema(String nodeCode) {
        NodeContract c = contract(nodeCode);
        return c == null ? null : c.outputSchema();
    }

    /** schema.properties 顶层字段；未知节点返回空集。 */
    @SuppressWarnings("unchecked")
    public static Set<String> propertyKeys(String nodeCode) {
        Map<String, Object> schema = outputSchema(nodeCode);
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

    /** schema.required 顶层字段；未知节点返回空列表。 */
    @SuppressWarnings("unchecked")
    public static List<String> requiredKeys(String nodeCode) {
        Map<String, Object> schema = outputSchema(nodeCode);
        if (schema == null) {
            return List.of();
        }
        Object required = schema.get("required");
        if (!(required instanceof List<?> list)) {
            return List.of();
        }
        List<String> keys = new java.util.ArrayList<>();
        for (Object key : list) {
            keys.add(String.valueOf(key));
        }
        return List.copyOf(keys);
    }

    /**
     * 后端派生、模型不得作为主输出的字段。
     * P10 {@code questions} 由 items.question 回填；P11 {@code issues} 由 issueItems.message 回填。
     */
    public static Set<String> derivedKeys(String nodeCode) {
        if (nodeCode == null) {
            return Set.of();
        }
        return switch (nodeCode.trim().toUpperCase()) {
            case "P10" -> Set.of("questions");
            case "P11" -> Set.of("issues", "status");
            default -> Set.of();
        };
    }

    private static NodeContract contract(String nodeCode) {
        if (nodeCode == null || nodeCode.isBlank()) {
            return null;
        }
        return switch (nodeCode.trim().toUpperCase()) {
            case "P01" -> P01;
            case "P02" -> P02;
            case "P03" -> P03;
            case "P04" -> P04;
            case "P05" -> P05;
            case "P05_BATCH_CONTRACT_DISPUTES" -> P05_BATCH;
            case "P06" -> P06;
            case "P07" -> P07;
            case "P08" -> P08;
            case "P09" -> P09;
            case "P10" -> P10;
            case "P11" -> P11;
            default -> null;
        };
    }

    private record NodeContract(List<String> inputKeys, Map<String, Object> outputSchema) {
    }

    private static final NodeContract P01 = new NodeContract(
            List.of("rawText"),
            object(
                    List.of("materialType", "extractedText"),
                    props(
                            "materialType", string(),
                            "extractedText", string())));

    private static final NodeContract P02 = new NodeContract(
            List.of("summary", "analysisFocus", "court", "judge", "attachments"),
            object(
                    List.of("summary", "analysisFocus", "court", "judge", "attachmentDigest"),
                    props(
                            "summary", string(),
                            "analysisFocus", string(),
                            "court", string(),
                            "judge", string(),
                            "attachmentDigest", array(string()))));

    private static final NodeContract P03 = new NodeContract(
            List.of("sync"),
            object(
                    List.of(
                            "plaintiffs",
                            "defendants",
                            "thirdParties",
                            "causeOfAction",
                            "causeCode",
                            "causeId",
                            "causeFullPath",
                            "facts",
                            "claims"),
                    props(
                            "plaintiffs", array(string()),
                            "defendants", array(string()),
                            "thirdParties", array(string()),
                            "causeOfAction", string(),
                            "causeCode", string(),
                            "causeId", number(),
                            "causeFullPath", string(),
                            "facts", array(string()),
                            "paymentPhases", array(object(
                                    List.of("phase", "conditions", "source", "status"),
                                    props("phase", string(), "ratio", string(), "amount", string(),
                                            "conditions", string(), "dueRule", string(), "source", string(), "status", string()))),
                            "pendingChecks", array(string()),
                            "gaps",
                            array(object(
                                    List.of("item", "impact"),
                                    props("item", string(), "impact", string()))),
                            "claims", array(string()),
                            "suggestedClaims", array(object(
                                    List.of("text", "rationale"),
                                    props("text", string(), "rationale", string(),
                                            "source", string(), "status", string()))))));

    private static final NodeContract P04 = new NodeContract(
            List.of(
                    "causeName",
                    "causeCode",
                    "parties",
                    "factBullets",
                    "claimBullets",
                    "conflicts",
                    "rules"),
            object(
                    List.of("disputes"),
                    props(
                            "disputes",
                            array(object(
                                    List.of("id", "title", "factBasis", "retrievalQuery"),
                                    props(
                                            "id", string(),
                                            "title", string(),
                                            "disputeType", string(),
                                            "factBasis", string(),
                                            "retrievalQuery", string(),
                                            "elaboration", string()))))));

    private static final NodeContract P05 = new NodeContract(
            List.of("disputes", "rules", "relatedFactBullets", "relatedClaims", "retrievalHits"),
            object(
                    List.of("disputes"),
                    props(
                            "disputes",
                            array(object(
                                    List.of("id", "title", "elaboration", "retrievalQuery"),
                                    props(
                                            "id", string(),
                                            "title", string(),
                                            "disputeType", string(),
                                            "elaboration", string(),
                                            "retrievalQuery", string()))))));

    /** 根治路径批量合同争点阐释：结构化字段 + authorityRefs 白名单。 */
    private static final NodeContract P05_BATCH = new NodeContract(
            List.of("disputes", "resolvedRules", "authorityCitations", "paymentConditions", "pendingCheckIds"),
            object(
                    List.of("disputes"),
                    props(
                            "disputes",
                            array(object(
                                    List.of(
                                            "issueId",
                                            "claimantView",
                                            "respondentView",
                                            "unprovenElements",
                                            "authorityRefs",
                                            "cautiousPreliminaryView",
                                            "evidenceActions"),
                                    props(
                                            "issueId", string(),
                                            "title", string(),
                                            "claimantView", string(),
                                            "respondentView", string(),
                                            "establishedFacts", array(string()),
                                            "unprovenElements", array(string()),
                                            "authorityRefs", array(string()),
                                            "cautiousPreliminaryView", string(),
                                            "evidenceActions", array(string()),
                                            "elaboration", string()))))));

    private static final NodeContract P06 = new NodeContract(
            List.of("organize", "disputes", "检索命中"),
            object(
                    List.of("note", "similarCases"),
                    props(
                            "note", string(),
                            "sampleCount", number(),
                            "sampleScope", string(),
                            "filterCriteria", string(),
                            "dataGaps", string(),
                            "supportingFactors", array(string()),
                            "unfavorableFactors", array(string()),
                            "sourceIds", array(string()),
                            "similarCases",
                            array(object(
                                    List.of("title", "retrievalHitId"),
                                    props(
                                            "title", string(),
                                            "caseNo", string(),
                                            "retrievalHitId", string(),
                                            "court", string(),
                                            "date", string(),
                                            "result", string(),
                                            "sourceIds", array(string())))))));

    private static final NodeContract P07 = new NodeContract(
            List.of("organize", "disputes", "检索命中"),
            object(
                    List.of("statutes", "cases", "emptyHint"),
                    props(
                            "statutes",
                            array(object(
                                    List.of("retrievalHitId"),
                                    props(
                                            "name", string(),
                                            "articleNo", string(),
                                            "articleTextLocator", string(),
                                            "retrievalHitId", string(),
                                            "content", string(),
                                            "effectiveness", string(),
                                            "behaviorTimeNote", string(),
                                            "currentNote", string(),
                                            "sourceIds", array(string())))),
                            "cases", array(object(
                                    List.of("retrievalHitId"),
                                    props(
                                            "title", string(),
                                            "caseNo", string(),
                                            "retrievalHitId", string(),
                                            "court", string(),
                                            "date", string(),
                                            "sourceIds", array(string())))),
                            "emptyHint", string(),
                            "sourceIds", array(string()))));

    private static final NodeContract P08 = new NodeContract(
            List.of("organize", "disputes", "检索命中"),
            object(
                    List.of("title", "sections"),
                    props(
                            "title", string(),
                            "sections",
                            array(object(
                                    List.of("h", "body"),
                                    props("h", string(), "body", string(), "sourceIds", array(string())))),
                            "sourceIds", array(string()))));

    private static final NodeContract P09 = new NodeContract(
            List.of("organize", "disputes"),
            object(
                    List.of("existing", "toCollect"),
                    props(
                            "existing",
                            array(object(
                                    List.of("name", "purpose"),
                                    props("name", string(), "purpose", string(), "sourceIds", array(string())))),
                            "toCollect",
                            array(object(
                                    List.of("name", "purpose"),
                                    props("name", string(), "purpose", string(), "sourceIds", array(string())))),
                            "sourceIds", array(string()))));

    private static final NodeContract P10 = new NodeContract(
            List.of("organize", "disputes"),
            object(
                    List.of("items"),
                    props(
                            "items",
                            array(object(
                                    List.of("question", "answer"),
                                    props("question", string(), "answer", string(), "sourceIds", array(string())))),
                            "questions", array(string()),
                            "sourceIds", array(string()))));

    private static final NodeContract P11 = new NodeContract(
            List.of("results", "检索命中"),
            object(
                    List.of("passed", "issueItems"),
                    props(
                            "passed", bool(),
                            "issues", array(string()),
                            "issueItems",
                            array(object(
                                    List.of("code", "severity", "message"),
                                    props(
                                            "code", string(),
                                            "severity", string(),
                                            "fieldPath", string(),
                                            "message", string(),
                                            "module", string(),
                                            "reRunHint", string()))),
                            "status", string(),
                            "purifiedResults", object())));

    private static Map<String, Object> object() {
        return Map.of("type", "object");
    }

    private static Map<String, Object> object(List<String> required, Map<String, Object> properties) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("type", "object");
        m.put("properties", properties);
        m.put("required", List.copyOf(required));
        return m;
    }

    private static Map<String, Object> array(Map<String, Object> items) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("type", "array");
        m.put("items", items);
        return m;
    }

    private static Map<String, Object> string() {
        return Map.of("type", "string");
    }

    private static Map<String, Object> number() {
        return Map.of("type", "number");
    }

    private static Map<String, Object> bool() {
        return Map.of("type", "boolean");
    }

    @SuppressWarnings("unchecked")
    private static Map<String, Object> props(Object... keyAndSchema) {
        if (keyAndSchema.length % 2 != 0) {
            throw new IllegalArgumentException("props 参数必须成对");
        }
        Map<String, Object> m = new LinkedHashMap<>();
        for (int i = 0; i < keyAndSchema.length; i += 2) {
            m.put(String.valueOf(keyAndSchema[i]), (Map<String, Object>) keyAndSchema[i + 1]);
        }
        return m;
    }
}
