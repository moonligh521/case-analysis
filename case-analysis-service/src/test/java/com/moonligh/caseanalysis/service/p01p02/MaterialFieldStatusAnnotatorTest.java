package com.moonligh.caseanalysis.service.p01p02;

import static org.junit.jupiter.api.Assertions.assertEquals;

import com.moonligh.caseanalysis.infra.docparse.LargeMaterialRuntimeRepository;
import com.moonligh.caseanalysis.infra.docparse.LegalFieldType;
import java.math.BigDecimal;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

class MaterialFieldStatusAnnotatorTest {

    @Test
    void pendingAmountDoesNotUpgradeAtomicFact() {
        MaterialFieldCandidate amount = new MaterialFieldCandidate();
        amount.setFieldType(LegalFieldType.AMOUNT);
        amount.setNormalizedValue("1280000");
        amount.setCandidateStatus(FieldCandidateStatus.PENDING_VERIFY);
        amount.setConfidence(0.42);
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("quote", "合同总价人民币1,280,000元");
        payload.put("certainty", "UNCERTAIN");
        var fact = new LargeMaterialRuntimeRepository.AtomicFact(
                "f1", "AMOUNT", "k1", payload, 1, 1, "合同总价人民币1,280,000元",
                new BigDecimal("0.6500"), "TO_VERIFY");

        var annotated = MaterialFieldStatusAnnotator.annotate(List.of(fact), List.of(amount)).get(0);
        @SuppressWarnings("unchecked")
        Map<String, Object> out = (Map<String, Object>) annotated.payload();
        assertEquals("PENDING_VERIFY", out.get("fieldStatus"));
        assertEquals("UNCERTAIN", out.get("certainty"));
        assertEquals("TO_VERIFY", annotated.status());
    }

    @Test
    void confirmedFieldMarksMaterialSupportedNotProven() {
        MaterialFieldCandidate amount = new MaterialFieldCandidate();
        amount.setFieldType(LegalFieldType.AMOUNT);
        amount.setNormalizedValue("1280000");
        amount.setCandidateStatus(FieldCandidateStatus.FIELD_CONFIRMED);
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("quote", "1280000");
        var fact = new LargeMaterialRuntimeRepository.AtomicFact(
                "f1", "AMOUNT", "k1", payload, 1, 1, "1280000",
                new BigDecimal("0.9000"), "TO_VERIFY");

        var annotated = MaterialFieldStatusAnnotator.annotate(List.of(fact), List.of(amount)).get(0);
        @SuppressWarnings("unchecked")
        Map<String, Object> out = (Map<String, Object>) annotated.payload();
        assertEquals("MATERIAL_SUPPORTED", out.get("fieldStatus"));
        assertEquals("TO_VERIFY", annotated.status());
    }
}
