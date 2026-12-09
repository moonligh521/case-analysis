package com.moonligh.caseanalysis.service.caseanalysis.quality;

import com.moonligh.caseanalysis.domain.caseanalysis.model.CaseFactSemanticType;
import com.moonligh.caseanalysis.material.CaseMaterialFactSet;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/** Production classifier for structured material facts; it does not infer from incidental words. */
public final class CaseFactSemanticClassifier {
    private CaseFactSemanticClassifier() {}

    public static CaseFactSemanticType classify(CaseMaterialFactSet.CaseMaterialFact fact) {
        if (fact == null) return CaseFactSemanticType.OTHER;
        CaseFactSemanticType raw = CaseFactSemanticType.from(fact.type());
        Map<String, Object> payload = fact.payload() == null ? Map.of() : fact.payload();
        Set<String> keys = payload.keySet().stream()
                .filter(java.util.Objects::nonNull)
                .map(key -> key.replace("_", "").toLowerCase(Locale.ROOT))
                .collect(java.util.stream.Collectors.toSet());
        if (raw == CaseFactSemanticType.CAUSATION
                || raw == CaseFactSemanticType.MEDICAL_CAUSATION
                || keys.contains("causalmechanism")
                || keys.contains("mechanism")) {
            return CaseFactSemanticType.CAUSAL_MECHANISM;
        }
        boolean explicitSequence = keys.contains("beforeevent") && keys.contains("afterevent");
        boolean timedRelation = keys.stream().anyMatch(key -> key.endsWith("time"))
                && payload.values().stream().filter(java.util.Objects::nonNull)
                        .map(String::valueOf).map(String::toUpperCase)
                        .anyMatch(value -> value.equals("BEFORE") || value.equals("AFTER"));
        if (raw == CaseFactSemanticType.TEMPORAL_SEQUENCE || explicitSequence || timedRelation) {
            return CaseFactSemanticType.TEMPORAL_SEQUENCE;
        }
        return raw;
    }

}
