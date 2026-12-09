package com.moonligh.caseanalysis.domain.caseanalysis.ledger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.moonligh.caseanalysis.common.core.exception.LegalAiException;
import com.moonligh.caseanalysis.domain.caseanalysis.model.CaseElementSlot;
import com.moonligh.caseanalysis.domain.caseanalysis.model.CaseFact;
import com.moonligh.caseanalysis.domain.caseanalysis.model.CaseOrganizeSnapshot;
import com.moonligh.caseanalysis.domain.caseanalysis.model.StandaloneInputPack;
import com.moonligh.caseanalysis.material.CaseMaterialFactSet;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

class CanonicalLedgerAssemblerTest {

    @Test
    void writesCanonicalLedgersAndProjectsLegacySlots() {
        CaseFact fact = new CaseFact();
        fact.setCaseFactId("F-1");
        fact.setProposition("双方签订合同");
        fact.setStatus("PROVEN");
        fact.setSourceType("MATERIAL");
        fact.setSemanticType("CONTRACT_FORMATION");
        CaseOrganizeSnapshot snapshot = new CaseOrganizeSnapshot();
        snapshot.setScenarioType("CONTRACT");
        snapshot.setScenarioTypes(List.of("SALE"));
        snapshot.setCaseFacts(List.of(fact));

        CanonicalLedgerAssembler assembler = new CanonicalLedgerAssembler(
                DomainRulePackRegistry.loadDefaults(),
                new PropositionLedgerCompiler(),
                new ElementLedgerCompiler(),
                new ElementValidator());
        assembler.compileInto("S-1", "R-1", snapshot);

        assertEquals(1, snapshot.getPropositions().size());
        assertFalse(snapshot.getElements().isEmpty());
        assertEquals(snapshot.getElements().size(), snapshot.getElementSlots().size());
    }

    @Test
    void productionAssemblyUsesFrozenMaterialWithoutFixtureProvenStatus() {
        CaseOrganizeSnapshot snapshot = new CaseOrganizeSnapshot();
        snapshot.setScenarioType("CONTRACT");
        snapshot.setScenarioTypes(List.of("CONTRACT"));
        StandaloneInputPack pack = pack("设备已经交付", "PERFORMANCE");
        Instant compiledAt = Instant.parse("2026-02-03T04:05:06Z");
        Clock clock = Clock.fixed(compiledAt, ZoneOffset.UTC);
        CanonicalLedgerAssembler assembler = new CanonicalLedgerAssembler(
                DomainRulePackRegistry.loadDefaults(),
                new PropositionLedgerCompiler(clock),
                new ElementLedgerCompiler(clock),
                new ElementValidator(),
                clock);

        assembler.compileInto(pack, "9", snapshot);

        assertEquals(InformationState.MATERIAL_PROVEN, snapshot.getPropositions().get(0).getInformationState());
        assertEquals(SupportStatus.SUPPORTED, byCode(snapshot, "PERFORMANCE").getSupportStatus());
        assertEquals("9", snapshot.getLedgerFactRevision());
        assertTrue(snapshot.getPropositions().stream().allMatch(p -> compiledAt.equals(p.getCreatedAt())));
        assertTrue(snapshot.getElements().stream().allMatch(e -> compiledAt.equals(e.getCreatedAt())));
        assertEquals("PERFORMANCE", snapshot.getElementSlots().stream()
                .filter(slot -> "义务履行".equals(slot.getName())).findFirst().orElseThrow().getCode());
        assertFalse(snapshot.getElementSlots().stream()
                .map(CaseElementSlot::getImpact)
                .anyMatch(text -> text != null && text.startsWith("请补充")));
    }

    @Test
    void unresolvedAddsQuestionWithoutErasingExistingLegacySlots() {
        CaseOrganizeSnapshot snapshot = new CaseOrganizeSnapshot();
        snapshot.setScenarioType("UNRESOLVED");
        CaseElementSlot existing = new CaseElementSlot();
        existing.setCode("LEGACY");
        existing.setName("既有人工槽位");
        snapshot.setElementSlots(List.of(existing));
        CanonicalLedgerAssembler assembler = new CanonicalLedgerAssembler(
                DomainRulePackRegistry.loadDefaults(),
                new PropositionLedgerCompiler(),
                new ElementLedgerCompiler(),
                new ElementValidator());

        assembler.compileInto(pack("", "OTHER"), "1", snapshot);

        assertTrue(snapshot.getElementSlots().stream().anyMatch(slot -> "LEGACY".equals(slot.getCode())));
        assertEquals(SupportStatus.UNKNOWN, byCode(snapshot, "SCENARIO_CLASSIFICATION").getSupportStatus());
        assertFalse(byCode(snapshot, "SCENARIO_CLASSIFICATION").getMissingFactQuestions().isEmpty());
    }

    @Test
    void validatorFailureBecomesStructuredP03NotReady() {
        ElementValidator validator = org.mockito.Mockito.mock(ElementValidator.class);
        org.mockito.Mockito.doThrow(new IllegalStateException("dangling"))
                .when(validator).requireValid(org.mockito.ArgumentMatchers.any(), org.mockito.ArgumentMatchers.any(),
                        org.mockito.ArgumentMatchers.any());
        CanonicalLedgerAssembler assembler = new CanonicalLedgerAssembler(
                DomainRulePackRegistry.loadDefaults(),
                new PropositionLedgerCompiler(),
                new ElementLedgerCompiler(),
                validator);

        LegalAiException error = assertThrows(
                LegalAiException.class,
                () -> assembler.compileInto(pack("设备已经交付", "PERFORMANCE"), "1", readySnapshot()));

        assertEquals("P03_NOT_READY", error.getErrorCode());
    }

    private static CaseOrganizeSnapshot readySnapshot() {
        CaseOrganizeSnapshot snapshot = new CaseOrganizeSnapshot();
        snapshot.setScenarioType("CONTRACT");
        snapshot.setScenarioTypes(List.of("CONTRACT"));
        return snapshot;
    }

    private static AnalysisElement byCode(CaseOrganizeSnapshot snapshot, String code) {
        return snapshot.getElements().stream().filter(e -> code.equals(e.getElementCode())).findFirst().orElseThrow();
    }

    private static StandaloneInputPack pack(String quote, String type) {
        List<CaseMaterialFactSet.CaseMaterialFact> facts = quote.isBlank()
                ? List.of()
                : List.of(new CaseMaterialFactSet.CaseMaterialFact(
                        "legacy", type, "event", Map.of("description", quote),
                        List.of(new CaseMaterialFactSet.EvidenceRef(
                                "a1", "材料.pdf", 1, 1, "raw-1", quote, "0.95"))));
        return new StandaloneInputPack(
                "S-1", "input-1", Instant.parse("2026-01-01T00:00:00Z"), "", "", "", "",
                "CASE_READY", List.of(), facts, List.of(), List.of(), List.of(), List.of(), List.of());
    }
}
