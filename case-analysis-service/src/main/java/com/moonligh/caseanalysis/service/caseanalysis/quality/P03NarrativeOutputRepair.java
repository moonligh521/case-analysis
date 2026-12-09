package com.moonligh.caseanalysis.service.caseanalysis.quality;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.moonligh.caseanalysis.service.caseanalysis.CaseAnalysisJsonSupport;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

@Component
@RequiredArgsConstructor
public class P03NarrativeOutputRepair {

    private static final List<String> ARRAY_FIELDS = List.of(
            "plaintiffs", "defendants", "thirdParties", "facts", "claims", "pendingChecks");

    private final ObjectMapper objectMapper;

    public String repair(String raw) throws Exception {
        if (!StringUtils.hasText(raw)) {
            throw new IllegalStateException("P03 narrative 输出为空");
        }
        String extracted = CaseAnalysisJsonSupport.extractJsonObject(raw);
        extracted = CaseAnalysisJsonSupport.ensureJacksonParseable(objectMapper, extracted);
        JsonNode root = objectMapper.readTree(extracted);
        if (!root.isObject()) {
            throw new IllegalStateException("P03 narrative 根节点须为对象");
        }
        ObjectNode obj = (ObjectNode) root;
        removeUnknownFields(obj);
        for (String field : ARRAY_FIELDS) {
            coerceArray(obj, field);
        }
        if (obj.has("causeOfActionCandidate") && !obj.has("causeOfAction")) {
            obj.put("causeOfAction", obj.path("causeOfActionCandidate").asText(""));
        }
        return objectMapper.writeValueAsString(obj);
    }

    public boolean hasCoreNarrativeFields(String json) {
        try {
            JsonNode root = objectMapper.readTree(json);
            return hasParty(root) && root.has("facts") && root.path("facts").isArray()
                    && root.has("pendingChecks") && root.path("pendingChecks").isArray();
        } catch (Exception e) {
            return false;
        }
    }

    private static boolean hasParty(JsonNode root) {
        return (root.has("plaintiffs") && root.path("plaintiffs").size() > 0)
                || (root.has("defendants") && root.path("defendants").size() > 0);
    }

    private void removeUnknownFields(ObjectNode obj) {
        Iterator<Map.Entry<String, JsonNode>> it = obj.fields();
        while (it.hasNext()) {
            Map.Entry<String, JsonNode> entry = it.next();
            String key = entry.getKey();
            if ("paymentPhases".equals(key) || key.startsWith("_")) {
                it.remove();
            }
        }
    }

    private void coerceArray(ObjectNode obj, String field) {
        JsonNode node = obj.get(field);
        if (node == null || node.isNull()) {
            obj.set(field, objectMapper.createArrayNode());
            return;
        }
        if (node.isArray()) {
            return;
        }
        if (node.isTextual()) {
            ArrayNode arr = objectMapper.createArrayNode();
            if (StringUtils.hasText(node.asText())) {
                arr.add(node.asText());
            }
            obj.set(field, arr);
        }
    }
}
