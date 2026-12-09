package com.moonligh.caseanalysis.service.caseanalysis.quality;

import static org.junit.jupiter.api.Assertions.assertEquals;

import com.moonligh.caseanalysis.domain.caseanalysis.model.CaseFactSemanticType;
import com.moonligh.caseanalysis.material.CaseMaterialFactSet;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

class CaseFactSemanticClassifierTest {
    @Test
    void structuredBeforeAfterFieldsProduceTemporalSequence() {
        var fact = material("EVENT", Map.of(
                "beforeEvent", "车辆碰撞",
                "afterEvent", "伤情出现",
                "eventTime", "2026-01-01"));

        assertEquals(CaseFactSemanticType.TEMPORAL_SEQUENCE,
                CaseFactSemanticClassifier.classify(fact));
    }

    @Test
    void causationTypeOrMechanismPayloadProducesCausalMechanism() {
        assertEquals(CaseFactSemanticType.CAUSAL_MECHANISM,
                CaseFactSemanticClassifier.classify(material(
                        "CAUSATION", Map.of("mechanism", "外力直接造成骨折"))));
        assertEquals(CaseFactSemanticType.CAUSAL_MECHANISM,
                CaseFactSemanticClassifier.classify(material(
                        "MEDICAL_CAUSATION", Map.of("participation", "80%"))));
    }

    private static CaseMaterialFactSet.CaseMaterialFact material(String type, Map<String, Object> payload) {
        return new CaseMaterialFactSet.CaseMaterialFact(
                "m-1", type, "event", payload,
                List.of(new CaseMaterialFactSet.EvidenceRef(
                        "a", "材料.pdf", 1, 1, "f-1", "原文", "0.9")));
    }
}
