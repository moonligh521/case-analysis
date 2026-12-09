package com.moonligh.caseanalysis.domain.caseanalysis.ledger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.Map;
import java.util.Set;
import java.util.List;
import org.junit.jupiter.api.Test;

class DomainRulePackRegistryTest {

    private final DomainRulePackRegistry registry = DomainRulePackRegistry.loadDefaults();

    @Test
    void mixedLoadsBothCoresAndApplicableEnhancements() {
        List<DomainRulePack> packs = registry.resolve("MIXED", List.of("SALE", "PERSONAL_INJURY"));

        assertEquals(
                List.of("CONTRACT_CORE", "TORT_CORE", "SALE", "PERSONAL_INJURY"),
                packs.stream().map(DomainRulePack::code).toList());
    }

    @Test
    void allFrozenEnhancementsAddElements() {
        for (String scenario : List.of("SALE", "SERVICE", "PERSONAL_INJURY", "PREMISES")) {
            List<DomainRulePack> packs = registry.resolve(
                    List.of("SALE", "SERVICE").contains(scenario) ? "CONTRACT" : "TORT",
                    List.of(scenario));
            assertTrue(packs.stream().anyMatch(p -> scenario.equals(p.code()) && !p.elements().isEmpty()));
        }
    }

    @Test
    void unknownSubtypeKeepsCoreAndEmitsVisibleNotice() {
        DomainRulePackRegistry.Resolution result =
                registry.resolveWithNotices("CONTRACT", List.of("UNKNOWN_CONTRACT_KIND"));

        assertTrue(result.packs().stream().anyMatch(p -> "CONTRACT_CORE".equals(p.code())));
        assertEquals(List.of("未加载专项增强规则：UNKNOWN_CONTRACT_KIND"), result.notices());
    }

    @Test
    void coreOnlyRealRouteStillEmitsVisibleNoEnhancementNotice() {
        DomainRulePackRegistry.Resolution result =
                registry.resolveWithNotices("CONTRACT", List.of("CONTRACT"));

        assertEquals(List.of("未加载专项增强规则"), result.notices());
    }

    @Test
    void resourcesAreVersioned() {
        assertTrue(registry.resolve("TORT", List.of()).stream()
                .allMatch(pack -> pack.version() != null && !pack.version().isBlank()));
    }

    @Test
    void productionResourcesCoverEveryFrozenElementAndQuestion() {
        Map<String, Integer> expectedCounts = Map.of(
                "CONTRACT_CORE", 12,
                "TORT_CORE", 12,
                "SALE", 8,
                "SERVICE", 7,
                "PERSONAL_INJURY", 8,
                "PREMISES", 3);
        List<DomainRulePack> all = registry.resolve(
                "MIXED", List.of("SALE", "SERVICE", "PERSONAL_INJURY", "PREMISES"));

        for (DomainRulePack pack : all) {
            assertEquals(expectedCounts.get(pack.code()), pack.elements().size(), pack.code());
            assertEquals(
                    pack.elements().size(),
                    pack.elements().stream().map(ElementRule::elementCode).collect(java.util.stream.Collectors.toSet()).size(),
                    pack.code());
            assertTrue(pack.elements().stream().allMatch(rule ->
                    rule.missingQuestion() != null
                            && !rule.missingQuestion().isBlank()
                            && Importance.valueOf(rule.importance()) != null));
        }
    }

    @Test
    void frozenCoreCodesAreComplete() {
        assertEquals(
                Set.of("CONTRACT_RELATION", "FORMATION", "VALIDITY", "PRIMARY_OBLIGATION",
                        "PERFORMANCE", "OBLIGATION_TRIGGER", "BREACH", "DEFENCE_EXEMPTION",
                        "LOSS", "CONTRACT_CAUSATION", "LIABILITY_SCOPE", "LIMITATION_PROCEDURE"),
                registry.resolve("CONTRACT", List.of()).get(0).elements().stream()
                        .map(ElementRule::elementCode).collect(java.util.stream.Collectors.toSet()));
        assertEquals(
                Set.of("PROTECTED_INTEREST", "TORT_ACT", "RESPONSIBLE_PARTY", "ATTRIBUTION_BASIS",
                        "FAULT", "DAMAGE", "CAUSATION", "JOINT_VICARIOUS_LIABILITY",
                        "MITIGATION_EXEMPTION", "LOSS_ITEMS", "COMPENSATION_SCOPE", "TORT_LIMITATION"),
                registry.resolve("TORT", List.of()).get(0).elements().stream()
                        .map(ElementRule::elementCode).collect(java.util.stream.Collectors.toSet()));
    }

    @Test
    void enhancementPacksAreFilteredByLegalDomain() {
        assertEquals(
                List.of("CONTRACT_CORE", "SALE", "SERVICE"),
                registry.resolve("CONTRACT", List.of("SALE", "SERVICE", "PERSONAL_INJURY", "PREMISES"))
                        .stream().map(DomainRulePack::code).toList());
        assertEquals(
                List.of("TORT_CORE", "PERSONAL_INJURY", "PREMISES"),
                registry.resolve("TORT", List.of("SALE", "SERVICE", "PERSONAL_INJURY", "PREMISES"))
                        .stream().map(DomainRulePack::code).toList());
        assertEquals(
                List.of("CONTRACT_CORE", "TORT_CORE", "SALE", "SERVICE", "PERSONAL_INJURY", "PREMISES"),
                registry.resolve("MIXED", List.of("SALE", "SERVICE", "PERSONAL_INJURY", "PREMISES"))
                        .stream().map(DomainRulePack::code).toList());
    }

    @Test
    void mixedEmitsNoticeForEachDomainWithoutEnhancement() {
        assertEquals(
                List.of("未加载侵权专项增强规则"),
                registry.resolveWithNotices("MIXED", List.of("SALE")).notices());
        assertEquals(
                List.of("未加载合同专项增强规则"),
                registry.resolveWithNotices("MIXED", List.of("PERSONAL_INJURY")).notices());
        assertEquals(
                List.of("未加载合同专项增强规则", "未加载侵权专项增强规则"),
                registry.resolveWithNotices("MIXED", List.of()).notices());
        assertTrue(registry.resolveWithNotices("MIXED", List.of("SALE", "PREMISES")).notices().isEmpty());
    }
}
