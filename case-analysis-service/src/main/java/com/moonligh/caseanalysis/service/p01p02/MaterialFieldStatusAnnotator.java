package com.moonligh.caseanalysis.service.p01p02;

import com.moonligh.caseanalysis.infra.docparse.LargeMaterialRuntimeRepository;
import com.moonligh.caseanalysis.infra.docparse.LegalFieldType;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 把字段确认状态写入原子事实，禁止文件确认或待核字段升级为已证明。
 */
public final class MaterialFieldStatusAnnotator {

    private MaterialFieldStatusAnnotator() {}

    public static List<LargeMaterialRuntimeRepository.AtomicFact> annotate(
            List<LargeMaterialRuntimeRepository.AtomicFact> facts, List<MaterialFieldCandidate> candidates) {
        if (facts == null || facts.isEmpty()) {
            return facts == null ? List.of() : facts;
        }
        List<LargeMaterialRuntimeRepository.AtomicFact> out = new ArrayList<>();
        for (LargeMaterialRuntimeRepository.AtomicFact fact : facts) {
            MaterialFieldCandidate match = match(fact, candidates);
            if (match == null || !(fact.payload() instanceof Map<?, ?> raw)) {
                out.add(fact);
                continue;
            }
            Map<String, Object> payload = new LinkedHashMap<>();
            raw.forEach((k, v) -> payload.put(String.valueOf(k), v));
            String fieldStatus = toFactFieldStatus(match.getCandidateStatus());
            payload.put("fieldStatus", fieldStatus);
            if ("PENDING_VERIFY".equals(fieldStatus) || "CANDIDATE".equals(fieldStatus)) {
                payload.put("certainty", "UNCERTAIN");
            }
            out.add(new LargeMaterialRuntimeRepository.AtomicFact(
                    fact.factId(), fact.factType(), fact.factKey(), payload,
                    fact.pageFrom(), fact.pageTo(), fact.quoteText(), fact.confidence(), "TO_VERIFY"));
        }
        return out;
    }

    private static String toFactFieldStatus(FieldCandidateStatus status) {
        if (status == FieldCandidateStatus.FIELD_CONFIRMED || status == FieldCandidateStatus.USER_CORRECTED) {
            return "MATERIAL_SUPPORTED";
        }
        if (status == FieldCandidateStatus.REJECTED) {
            return "REJECTED";
        }
        if (status == FieldCandidateStatus.PENDING_VERIFY) {
            return "PENDING_VERIFY";
        }
        return "CANDIDATE";
    }

    private static MaterialFieldCandidate match(
            LargeMaterialRuntimeRepository.AtomicFact fact, List<MaterialFieldCandidate> candidates) {
        if (fact == null || candidates == null) {
            return null;
        }
        LegalFieldType expected = switch (fact.factType() == null ? "" : fact.factType()) {
            case "AMOUNT" -> LegalFieldType.AMOUNT;
            case "PARTY" -> LegalFieldType.PARTY_NAME;
            case "PAYMENT" -> LegalFieldType.PAYMENT_PHASE;
            case "DELIVERY" -> LegalFieldType.DELIVERY;
            case "WARRANTY" -> LegalFieldType.WARRANTY;
            case "ACCEPTANCE" -> LegalFieldType.ACCEPTANCE;
            default -> null;
        };
        if (expected == null) {
            return null;
        }
        for (MaterialFieldCandidate c : candidates) {
            if (c != null && c.getFieldType() == expected) {
                return c;
            }
        }
        return null;
    }
}
