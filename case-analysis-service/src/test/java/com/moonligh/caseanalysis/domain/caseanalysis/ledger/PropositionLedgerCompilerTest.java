package com.moonligh.caseanalysis.domain.caseanalysis.ledger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.moonligh.caseanalysis.domain.caseanalysis.model.CaseFact;
import com.moonligh.caseanalysis.domain.caseanalysis.model.SourceRef;
import com.moonligh.caseanalysis.domain.caseanalysis.model.SourceRefType;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import org.junit.jupiter.api.Test;

class PropositionLedgerCompilerTest {

    private final PropositionLedgerCompiler compiler = new PropositionLedgerCompiler(
            Clock.fixed(Instant.parse("2026-01-01T00:00:00Z"), ZoneOffset.UTC));

    @Test
    void disputedFactCreatesContestedPropositionWithResolvableFactReference() {
        CaseFact fact = fact("CF-1", "双方对是否完成交付存在争议", "CONFLICTING", "MATERIAL");

        List<AnalysisProposition> result = compiler.compile(
                "S-1", "R-1", List.of(fact), List.of(TestRulePacks.contractCore()));

        assertEquals(1, result.size());
        assertEquals(InformationState.CONTESTED, result.get(0).getInformationState());
        assertEquals(SupportStatus.CONTESTED, result.get(0).getStatus());
        assertEquals(List.of("CF-1"), result.get(0).getSupportingFactIds());
        assertFalse(result.get(0).getSourceRefs().isEmpty());
    }

    @Test
    void oneFactMayProducePropositionsUsedBySeveralElements() {
        CaseFact fact = fact("CF-2", "双方签订买卖合同并约定交付货物", "PROVEN", "MATERIAL");

        List<AnalysisProposition> result = compiler.compile(
                "S-1", "R-1", List.of(fact), List.of(TestRulePacks.contractCore(), TestRulePacks.sale()));

        assertEquals(1, result.size());
        assertEquals(InformationState.MATERIAL_PROVEN, result.get(0).getInformationState());
        assertEquals(BurdenParty.UNSURE, result.get(0).getBurdenParty());
        assertEquals(BurdenType.ASSERTION, result.get(0).getBurdenType());
        assertEquals(ProofStrength.STRONG, result.get(0).getCurrentProofStrength());
        assertEquals(Instant.parse("2026-01-01T00:00:00Z"), result.get(0).getCreatedAt());
    }

    @Test
    void rejectedFactIsNeverAffirmativeSupport() {
        CaseFact fact = fact("CF-R", "设备已交付", "REJECTED", "MATERIAL");
        fact.setInformationState(InformationState.MISSING);

        AnalysisProposition result = compiler.compile(
                "S-1", "R-1", List.of(fact), List.of(TestRulePacks.contractCore())).get(0);

        assertEquals(SupportStatus.UNSUPPORTED, result.getStatus());
        assertTrue(result.getSupportingFactIds().isEmpty());
        assertEquals(List.of("CF-R"), result.getAdverseFactIds());
    }

    private static CaseFact fact(String id, String text, String status, String sourceType) {
        CaseFact fact = new CaseFact();
        fact.setCaseFactId(id);
        fact.setProposition(text);
        fact.setStatus(status);
        fact.setSourceType(sourceType);
        fact.setSemanticType("CONTRACT");
        fact.setInformationState(switch (status) {
            case "PROVEN" -> InformationState.MATERIAL_PROVEN;
            case "CONFLICTING" -> InformationState.CONTESTED;
            default -> InformationState.INFERRED;
        });
        fact.setSourceRefs(List.of(new SourceRef(
                null, null, null, null, id, text, null, SourceRefType.UPSTREAM_OBJECT, id)));
        return fact;
    }
}
