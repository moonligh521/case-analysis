package com.moonligh.caseanalysis.service.caseanalysis.quality.p11;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

class P11ProductionTortTechnicalFixtureTest {
    private final TortLogicValidator validator = new TortLogicValidator();

    @Test
    void productionLossItemsWithMatchingPayloadAllowsAmount() {
        var doc = P11TestFixtures.fromProductionFacts("TORT", "LOSS_ITEMS", List.of(
                P11TestFixtures.material("loss-1", "LOSS_ITEMS", "医疗费120000元",
                        Map.of("amount", "120000", "currency", "CNY")),
                P11TestFixtures.material("loss-2", "LOSS_ITEMS", "票据合计120000元",
                        Map.of("amount", "120000", "currency", "CNY"))));
        opinionRow(doc).put("conclusion", "损害赔偿金额为120000元");

        var issues = validator.validate(P11ValidationContext.from(doc));

        assertFalse(has(issues, "TORT_MODEL_DETERMINED_DAMAGES"), issues.toString());
    }

    @Test
    void productionOutputWithoutLossItemSourceBlocksAmount() {
        var doc = P11TestFixtures.clean("TORT");
        opinionRow(doc).put("conclusion", "损害赔偿金额为120000元");

        assertTrue(has(validator.validate(P11ValidationContext.from(doc)),
                "TORT_MODEL_DETERMINED_DAMAGES"));
    }

    @Test
    void productionCausationPayloadProducesMechanismAndAllowsConclusion() {
        var doc = P11TestFixtures.fromProductionFacts("TORT", "CAUSATION", List.of(
                P11TestFixtures.material("cause-1", "CAUSATION", "外力直接造成骨折",
                        Map.of("mechanism", "外力直接造成骨折")),
                P11TestFixtures.material("cause-2", "MEDICAL_CAUSATION", "鉴定参与度80%",
                        Map.of("participation", "80%"))));
        opinionRow(doc).put("conclusion", "医学参与度为80%");

        var issues = validator.validate(P11ValidationContext.from(doc));

        assertTrue(doc.getOrganize().getCaseFacts().stream()
                .allMatch(f -> "CAUSAL_MECHANISM".equals(f.getSemanticType())
                        || "CASE_FACT".equals(f.getSemanticType())));
        assertFalse(has(issues, "TORT_MODEL_DETERMINED_MEDICAL_CAUSATION"), issues.toString());
    }

    @Test
    void productionTemporalSequenceAloneBlocksCausation() {
        var doc = P11TestFixtures.fromProductionFacts("TORT", "CAUSATION", List.of(
                P11TestFixtures.material("sequence-1", "EVENT", "碰撞后出现伤情", Map.of(
                        "beforeEvent", "碰撞",
                        "afterEvent", "出现伤情",
                        "eventTime", "2026-01-01"))));

        var issues = validator.validate(P11ValidationContext.from(doc));

        assertTrue(doc.getOrganize().getCaseFacts().stream()
                .anyMatch(f -> "TEMPORAL_SEQUENCE".equals(f.getSemanticType())));
        assertTrue(has(issues, "TORT_TEMPORAL_SEQUENCE_AS_CAUSATION"), issues.toString());
    }

    private static Map<String, Object> opinionRow(
            com.moonligh.caseanalysis.infra.caseanalysis.CaseAnalysisSessionDocument doc) {
        return doc.getResults().getOpinion().getSections().stream()
                .filter(row -> "issue-1".equals(row.get("issueId"))).findFirst().orElseThrow();
    }

    private static boolean has(List<P11QualityIssue> issues, String code) {
        return issues.stream().anyMatch(i -> code.equals(i.code()));
    }
}
