package com.moonligh.caseanalysis.service.caseanalysis.quality;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.moonligh.caseanalysis.domain.caseanalysis.ledger.InformationState;
import com.moonligh.caseanalysis.domain.caseanalysis.model.CaseFact;
import com.moonligh.caseanalysis.domain.caseanalysis.model.CaseOrganizeSnapshot;
import com.moonligh.caseanalysis.domain.caseanalysis.model.StandaloneInputPack;
import com.moonligh.caseanalysis.domain.caseanalysis.model.SourceRefType;
import com.moonligh.caseanalysis.material.CaseMaterialFactSet;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

class CaseFactBridgeCanonicalTest {

    @Test
    void mapsFrozenMaterialUserConflictLawyerAndModelStates() {
        var material = material("legacy-material", "设备已经交付", "raw-1");
        var conflict = new CaseMaterialFactSet.CaseMaterialConflict(
                "EVENT", "delivery", List.of("legacy-material"), "双方记载不一致");
        StandaloneInputPack pack = pack(List.of(material), List.of(conflict), "用户主张设备尚未验收");
        CaseOrganizeSnapshot snapshot = new CaseOrganizeSnapshot();
        CaseFact lawyer = fact("human-old", "律师确认催告已经送达", "LAWYER_CONFIRMED", "LAWYER");
        CaseFact model = fact("model-old", "可能存在迟延交付", "PENDING_VERIFY", "AI");
        snapshot.setCaseFacts(List.of(lawyer, model));

        List<CaseFact> facts = CaseFactBridge.fromFrozenInput(pack, snapshot, "7");

        assertEquals(InformationState.CONTESTED, byText(facts, "设备已经交付").getInformationState());
        assertEquals(InformationState.USER_STATED, byText(facts, "用户主张设备尚未验收").getInformationState());
        assertEquals(InformationState.LAWYER_CONFIRMED, byText(facts, "律师确认催告已经送达").getInformationState());
        assertEquals(InformationState.INFERRED, byText(facts, "可能存在迟延交付").getInformationState());
        CaseFact frozen = byText(facts, "设备已经交付");
        assertEquals(SourceRefType.MATERIAL_SEGMENT, frozen.getSourceRefs().get(0).type());
        assertEquals("S-1", frozen.getSessionId());
        assertEquals(frozen.getCaseFactId(), frozen.getFactId());
        assertEquals("7", frozen.getRevision());
        assertEquals("CASE", frozen.getSubject());
        assertEquals("OTHER", frozen.getPredicate());
        assertEquals("设备已经交付", frozen.getObject());
        assertNotNull(frozen.getCreatedAt());
    }

    @Test
    void materialPageSegmentIsProvenWhenNotConflicted() {
        List<CaseFact> facts = CaseFactBridge.fromFrozenInput(
                pack(List.of(material("legacy-material", "设备已经交付", "raw-1")), List.of(), ""),
                new CaseOrganizeSnapshot(),
                "3");

        assertEquals(InformationState.MATERIAL_PROVEN, facts.get(0).getInformationState());
    }

    @Test
    void newMaterialWithoutDirectSourceFailsClosed() {
        var noAnchor = new CaseMaterialFactSet.CaseMaterialFact(
                "legacy", "EVENT", "delivery", Map.of("description", "设备已经交付"), List.of());

        assertThrows(
                IllegalStateException.class,
                () -> CaseFactBridge.fromFrozenInput(
                        pack(List.of(noAnchor), List.of(), ""), new CaseOrganizeSnapshot(), "3"));
    }

    @Test
    void stableIdsIgnoreOrderButSeparateContentAndRevision() {
        var first = material("legacy-1", "设备已经交付", "raw-1");
        var second = material("legacy-2", "价款为100万元", "raw-2");

        List<CaseFact> ordered = CaseFactBridge.fromFrozenInput(
                pack(List.of(first, second), List.of(), ""), new CaseOrganizeSnapshot(), "4");
        List<CaseFact> reversed = CaseFactBridge.fromFrozenInput(
                pack(List.of(second, first), List.of(), ""), new CaseOrganizeSnapshot(), "4");
        List<CaseFact> nextRevision = CaseFactBridge.fromFrozenInput(
                pack(List.of(first), List.of(), ""), new CaseOrganizeSnapshot(), "5");

        assertEquals(byText(ordered, "设备已经交付").getCaseFactId(),
                byText(reversed, "设备已经交付").getCaseFactId());
        assertNotEquals(ordered.get(0).getCaseFactId(), ordered.get(1).getCaseFactId());
        assertNotEquals(byText(ordered, "设备已经交付").getCaseFactId(), nextRevision.get(0).getCaseFactId());
        assertTrue(ordered.stream().allMatch(f -> "4".equals(f.getFactRevision())));
    }

    @Test
    void verifiedLawyerResolutionSurvivesIntoNextCanonicalCompilation() {
        var resolved = new com.moonligh.caseanalysis.domain.caseanalysis.model.FactItem();
        resolved.setFactId("lawyer-fact-1");
        resolved.setStatement("律师确认催告已经送达");
        resolved.setStatus("VERIFIED");
        resolved.setResolution("ACCEPTED");
        resolved.setEvidenceIds(List.of("ev-1"));
        CaseOrganizeSnapshot snapshot = new CaseOrganizeSnapshot();

        CaseFactBridge.mergeLawyerConfirmedFacts(List.of(resolved), snapshot);
        List<CaseFact> facts = CaseFactBridge.fromFrozenInput(
                pack(List.of(), List.of(), ""), snapshot, "8");

        CaseFact lawyer = byText(facts, "律师确认催告已经送达");
        assertEquals(InformationState.LAWYER_CONFIRMED, lawyer.getInformationState());
        assertEquals("LAWYER_CONFIRMATION", lawyer.getSourceRefs().get(0).type().name());
    }

    private static CaseFact byText(List<CaseFact> facts, String text) {
        return facts.stream().filter(f -> text.equals(f.getProposition())).findFirst().orElseThrow();
    }

    private static CaseFact fact(String id, String text, String status, String sourceType) {
        CaseFact fact = new CaseFact();
        fact.setCaseFactId(id);
        fact.setProposition(text);
        fact.setStatus(status);
        fact.setSourceType(sourceType);
        return fact;
    }

    private static CaseMaterialFactSet.CaseMaterialFact material(String id, String quote, String rawId) {
        return new CaseMaterialFactSet.CaseMaterialFact(
                id,
                "EVENT",
                "delivery",
                Map.of("description", quote),
                List.of(new CaseMaterialFactSet.EvidenceRef(
                        "a1", "材料.pdf", 2, 2, rawId, quote, "0.96")));
    }

    private static StandaloneInputPack pack(
            List<CaseMaterialFactSet.CaseMaterialFact> facts,
            List<CaseMaterialFactSet.CaseMaterialConflict> conflicts,
            String summary) {
        return new StandaloneInputPack(
                "S-1", "input-1", Instant.parse("2026-01-01T00:00:00Z"), summary, "", "", "",
                "CASE_READY", List.of(), facts, conflicts, List.of(), List.of(), List.of(), List.of());
    }
}
