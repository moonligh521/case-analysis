package com.moonligh.caseanalysis.service.caseanalysis.contract;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.Set;
import org.junit.jupiter.api.Test;

class PromptSchemaPublishGateTest {

    @Test
    void outputReqMatchesContractsForP04ToP11() {
        for (var e : PromptOutputReqCatalog.allCaseAnalysis().entrySet()) {
            assertDoesNotThrow(
                    () -> PromptSchemaPublishGate.rejectIfMisaligned(
                            e.getKey(), e.getValue(), CaseAnalysisNodeContracts.outputSchema(e.getKey())),
                    e.getKey());
        }
    }

    @Test
    void derivedFieldsAreNotRequired() {
        assertEquals(Set.of("questions"), CaseAnalysisNodeContracts.derivedKeys("P10"));
        assertTrue(CaseAnalysisNodeContracts.propertyKeys("P10").contains("questions"));
        assertFalse(CaseAnalysisNodeContracts.requiredKeys("P10").contains("questions"));
        assertEquals(Set.of("issues", "status"), CaseAnalysisNodeContracts.derivedKeys("P11"));
        assertTrue(CaseAnalysisNodeContracts.requiredKeys("P11").contains("issueItems"));
        assertFalse(CaseAnalysisNodeContracts.requiredKeys("P11").contains("issues"));
        assertEquals(Set.of("id", "title", "factBasis", "retrievalQuery"), nestedRequired("P04", "disputes"));
        assertEquals(Set.of("retrievalHitId"), nestedRequired("P07", "statutes"));
    }

    @Test
    void extraOutputReqFieldIsRejected() {
        assertThrows(IllegalStateException.class, () -> PromptSchemaPublishGate.rejectIfMisaligned(
                "P10", "{\"items\":[],\"questions\":[],\"sourceIds\":[],\"extra\":1}",
                CaseAnalysisNodeContracts.outputSchema("P10")));
    }

    @SuppressWarnings("unchecked")
    private static Set<String> nestedRequired(String node, String arrayField) {
        var schema = CaseAnalysisNodeContracts.outputSchema(node);
        var props = (java.util.Map<String, Object>) schema.get("properties");
        var field = (java.util.Map<String, Object>) props.get(arrayField);
        var items = (java.util.Map<String, Object>) field.get("items");
        return Set.copyOf((java.util.List<String>) items.get("required"));
    }
}
