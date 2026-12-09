package com.moonligh.caseanalysis.service.caseanalysis.goldset;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.tngtech.archunit.core.importer.ClassFileImporter;
import java.lang.reflect.Method;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.List;
import org.junit.jupiter.api.Test;

class GoldExecutionIsolationTest {

    @Test
    void executionPortAcceptsOnlyInputType() {
        Method execute = GoldCaseExecutionPort.class.getDeclaredMethods()[0];
        assertEquals(List.of(GoldCaseInput.class), List.of(execute.getParameterTypes()));
        assertFalse(Arrays.stream(CaseAnalysisGoldCase.Page.class.getDeclaredMethods())
                .anyMatch(method -> method.getName().equals("anchors")));
        assertFalse(Arrays.stream(CaseAnalysisGoldCase.Input.class.getDeclaredMethods())
                .anyMatch(method -> method.getName().equals("facts")));
    }

    @Test
    void adapterBytecodeUsesProductionBoundariesAndCannotConstructCanonicalFacts() throws Exception {
        String resource = "/" + DeterministicGoldCaseExecutionAdapter.class.getName().replace('.', '/') + ".class";
        String bytecode;
        try (var input = DeterministicGoldCaseExecutionAdapter.class.getResourceAsStream(resource)) {
            bytecode = new String(input.readAllBytes(), StandardCharsets.ISO_8859_1);
        }
        var imported = new ClassFileImporter().importClasses(DeterministicGoldCaseExecutionAdapter.class);
        var adapter = imported.get(DeterministicGoldCaseExecutionAdapter.class);
        assertFalse(adapter.getConstructorCallsFromSelf().stream().anyMatch(call ->
                call.getTargetOwner().getName()
                        .equals("com.moonligh.caseanalysis.domain.caseanalysis.model.CaseFact")));
        org.junit.jupiter.api.Assertions.assertTrue(bytecode.contains("P01MaterialExtractionService"));
        org.junit.jupiter.api.Assertions.assertTrue(bytecode.contains("ConfirmedMaterialFactSetExtractor"));
        org.junit.jupiter.api.Assertions.assertTrue(bytecode.contains("StandaloneInputPackAssembler"));
        org.junit.jupiter.api.Assertions.assertTrue(bytecode.contains("CanonicalLedgerAssembler"));
    }

    @Test
    void poisonedExpectedCannotChangeActualExecution() throws Exception {
        ObjectMapper mapper = new ObjectMapper();
        CaseAnalysisGoldCase original = GoldSetRegistry.fromClasspath(
                        new GoldCaseLoader(mapper, new GoldCaseSchemaValidator(mapper)), "goldset")
                .cases().get(0);
        CaseAnalysisGoldCase poisoned = new CaseAnalysisGoldCase(
                original.schemaVersion(), original.caseId(), original.domain(), original.scenarioCodes(),
                original.input(), original.executionFixture(), null);
        DeterministicGoldCaseExecutionAdapter adapter = new DeterministicGoldCaseExecutionAdapter();

        GoldCaseActualSnapshot first = adapter.execute(original.executionInput());
        GoldCaseActualSnapshot second = adapter.execute(poisoned.executionInput());

        assertEquals(signature(first), signature(second));
    }

    @Test
    void labelsDoNotAffectActualButRawOcrDoes() {
        ObjectMapper mapper = new ObjectMapper();
        CaseAnalysisGoldCase original = GoldSetRegistry.fromClasspath(
                        new GoldCaseLoader(mapper, new GoldCaseSchemaValidator(mapper)), "goldset")
                .cases().get(0);
        ObjectNode json = mapper.valueToTree(original);
        ((ObjectNode) json.at("/expected/sourceAnchors/0")).put("anchorId", "POISON-LABEL");
        CaseAnalysisGoldCase poisonedLabels = mapper.convertValue(json, CaseAnalysisGoldCase.class);
        DeterministicGoldCaseExecutionAdapter adapter = new DeterministicGoldCaseExecutionAdapter();
        assertEquals(signature(adapter.execute(original.executionInput())),
                signature(adapter.execute(poisonedLabels.executionInput())));

        ObjectNode rawChanged = mapper.valueToTree(original);
        ObjectNode page = (ObjectNode) rawChanged.get("input").get("confirmedOcr").get(0).get("pages").get(0);
        page.put("text", page.get("text").asText() + "补充备注");
        CaseAnalysisGoldCase changed = mapper.convertValue(rawChanged, CaseAnalysisGoldCase.class);
        assertNotEquals(signature(adapter.execute(original.executionInput())),
                signature(adapter.execute(changed.executionInput())));
    }

    @Test
    void productionP03FactsComeFromConfirmedMaterialStatusThroughCaseFactBridge() {
        ObjectMapper mapper = new ObjectMapper();
        CaseAnalysisGoldCase original = GoldSetRegistry.fromClasspath(
                        new GoldCaseLoader(mapper, new GoldCaseSchemaValidator(mapper)), "goldset")
                .cases().get(0);
        ObjectNode unreadable = mapper.valueToTree(original);
        ((ObjectNode) unreadable.at("/input/confirmedOcr/0/pages/0")).put("status", "UNREADABLE");
        CaseAnalysisGoldCase changed = mapper.convertValue(unreadable, CaseAnalysisGoldCase.class);
        DeterministicGoldCaseExecutionAdapter adapter = new DeterministicGoldCaseExecutionAdapter();

        GoldCaseActualSnapshot actual = adapter.execute(original.executionInput());
        GoldCaseActualSnapshot degraded = adapter.execute(changed.executionInput());
        assertFalse(actual.facts().isEmpty());
        assertFalse(actual.facts().stream()
                .filter(fact -> "MATERIAL".equals(fact.getSourceType()))
                .anyMatch(fact -> fact.getSourceMaterialFactIds().isEmpty()));
        assertNotEquals(
                actual.facts().stream().map(fact -> fact.getCaseFactId() + ":" + fact.getStatus()).toList(),
                degraded.facts().stream().map(fact -> fact.getCaseFactId() + ":" + fact.getStatus()).toList());
        GoldThresholdPolicy thresholds = new GoldThresholdPolicy();
        double baselineScore = new GoldSetRunner(thresholds)
                .run(new GoldSetRegistry(List.of(original))).metrics().p03FactRecall();
        double degradedScore = new GoldSetRunner(thresholds)
                .run(new GoldSetRegistry(List.of(changed))).metrics().p03FactRecall();
        org.junit.jupiter.api.Assertions.assertTrue(degradedScore < baselineScore);
    }

    private static List<String> signature(GoldCaseActualSnapshot actual) {
        return java.util.stream.Stream.of(
                        actual.p01Anchors().stream().map(Object::toString).toList().toString(),
                        actual.p02Candidates().stream().map(Object::toString).sorted().toList().toString(),
                        actual.facts().stream().map(f -> f.getCaseFactId() + ":" + f.getInformationState()).toList().toString(),
                        actual.propositions().stream().map(p -> p.getPropositionId() + ":" + p.getStatus()).toList().toString(),
                        actual.elements().stream().map(e -> e.getElementId() + ":" + e.getSupportStatus()).toList().toString(),
                        actual.issues().stream().map(i -> i.getIssueId() + ":" + i.getStatus()).toList().toString(),
                        actual.researchQuestions().stream().map(r -> r.getRqId() + ":" + r.getCoverageStatus()).toList().toString(),
                        actual.authorities().stream().map(a -> a.getRetrievalHitId() + ":" + a.getValidationStatus()).toList().toString(),
                        actual.issueConclusions().stream().map(c -> c.getIssueId() + ":" + c.getConclusionType()).toList().toString(),
                        actual.p11Findings().stream().map(p -> p.code() + ":" + p.severity()).toList().toString())
                .toList();
    }
}
