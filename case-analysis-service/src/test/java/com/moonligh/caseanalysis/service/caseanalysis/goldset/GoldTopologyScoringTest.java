package com.moonligh.caseanalysis.service.caseanalysis.goldset;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.moonligh.caseanalysis.domain.caseanalysis.ledger.AuthorityRef;
import com.moonligh.caseanalysis.domain.caseanalysis.ledger.IssueConclusion;
import com.moonligh.caseanalysis.domain.caseanalysis.ledger.ResearchQuestion;
import com.moonligh.caseanalysis.domain.caseanalysis.model.SourceRef;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;
import org.junit.jupiter.api.Test;

class GoldTopologyScoringTest {
    private final ObjectMapper mapper = new ObjectMapper().findAndRegisterModules();
    private final GoldCaseLoader loader = new GoldCaseLoader(mapper, new GoldCaseSchemaValidator(mapper));
    private final GoldSetRegistry registry = GoldSetRegistry.fromClasspath(loader, "goldset");

    @Test
    void everyCanonicalTopologyLayerIsComparedExactly() {
        assertLower("fact anchor", GoldMetrics::p03FactRecall, actual -> {
            var fact = actual.facts().get(0);
            SourceRef ref = fact.getSourceRefs().get(0);
            fact.setSourceRefs(List.of(new SourceRef(
                    ref.attachmentId(), ref.fileName(), ref.pageFrom(), ref.pageTo(), ref.factId(),
                    "poisoned quote", ref.confidence(), ref.type(), ref.refId())));
        });
        assertLower("fact amount", GoldMetrics::p03FactRecall,
                actual -> actual.facts().get(1).setAmount(new java.math.BigDecimal("1280001")));
        assertLower("fact unit", GoldMetrics::p03FactRecall,
                actual -> actual.facts().get(1).setUnit("角"));
        assertLower("proposition graph", GoldMetrics::p03PropositionRecall,
                actual -> actual.propositions().get(0).setSupportingFactIds(List.of()));
        assertLower("element graph", GoldMetrics::p03ElementRecall,
                actual -> expectedElement(actual).setSupportingFactIds(List.of("poisoned-fact")));
        assertLower("issue graph", GoldMetrics::p04IssueRecall,
                actual -> expectedIssue(actual).setElementIds(List.of()));
        assertLower("RQ coverage", GoldMetrics::p04ResearchQuestionRecall,
                actual -> expectedRq(actual).setCoverageStatus(ResearchQuestion.CoverageStatus.NO_AUTHORITY));
        assertLower("authority anchor", GoldMetrics::authorityRecall,
                actual -> expectedAuthority(actual).setValidationStatus(AuthorityRef.ValidationStatus.INVALID));
        assertLower("authority issue topology", GoldMetrics::authorityRecall,
                actual -> expectedAuthority(actual).setIssueIds(List.of("wrong-issue")));
        assertLower("conclusion graph", GoldMetrics::p05ConclusionRecall,
                actual -> expectedConclusion(actual).setAdverseElementIds(List.of()));
        assertLower("conclusion id", GoldMetrics::p05ConclusionRecall,
                actual -> expectedConclusion(actual).setConclusionId("poisoned"));
        assertLower("conclusion authority refs", GoldMetrics::p05ConclusionRecall,
                actual -> expectedConclusion(actual).setAuthorityRefs(List.of()));
        assertLower("conclusion counter refs", GoldMetrics::p05ConclusionRecall,
                actual -> expectedConclusion(actual).setCounterAuthorityRefs(List.of("extra")));
        assertLower("conclusion conditions", GoldMetrics::p05ConclusionRecall,
                actual -> expectedConclusion(actual).setConditions(List.of("extra")));
        assertLower("evidence gap graph", GoldMetrics::p09CriticalEvidenceGapRecall,
                actual -> actual.evidenceGaps().stream()
                        .filter(row -> registry.cases().get(0).expected().evidenceGaps().get(0).id()
                                .equals(row.getRowId()))
                        .findFirst().orElseThrow().setPriority("WRONG"));
        GoldCaseActualSnapshot actual =
                new DeterministicGoldCaseExecutionAdapter().execute(registry.cases().get(0).executionInput());
        GoldCaseActualSnapshot withoutP11 = new GoldCaseActualSnapshot(
                actual.p01Anchors(), actual.p02Candidates(), actual.facts(), actual.propositions(),
                actual.elements(), actual.issues(), actual.researchQuestions(), actual.authorities(),
                actual.issueConclusions(), actual.evidenceGaps(), List.of());
        GoldSetReport report = new GoldSetRunner(new GoldThresholdPolicy(), ignored -> withoutP11).run(registry);
        assertTrue(report.metrics().p11BlockerRecall() < 1.0, "P11 topology");
    }

    @Test
    void forbiddenIssueFalsePositiveCountsEachActivatedCode() {
        CaseAnalysisGoldCase source = registry.cases().get(0);
        ObjectNode json = mapper.valueToTree(source);
        ArrayNode forbidden = ((ObjectNode) json.get("expected")).withArray("forbiddenIssueElementCodes");
        forbidden.removeAll().add("FORBIDDEN_A").add("FORBIDDEN_B");
        CaseAnalysisGoldCase gold = mapper.convertValue(json, CaseAnalysisGoldCase.class);
        GoldCaseActualSnapshot actual = new DeterministicGoldCaseExecutionAdapter().execute(gold.executionInput());
        actual.issues().get(0).setElementCodes(List.of("FORBIDDEN_A", "FORBIDDEN_B"));

        GoldSetReport report = new GoldSetRunner(new GoldThresholdPolicy(), ignored -> actual)
                .run(new GoldSetRegistry(List.of(gold)));

        assertEquals(1.0, report.metrics().p04FalseActivationRate());
    }

    @Test
    void adverseCertainConclusionWithoutBasisIsUnsupported() {
        GoldCaseActualSnapshot actual =
                new DeterministicGoldCaseExecutionAdapter().execute(registry.cases().get(0).executionInput());
        IssueConclusion adverse = actual.issueConclusions().stream()
                .filter(row -> row.getConclusionType() == IssueConclusion.ConclusionType.ADVERSE)
                .findFirst().orElseThrow();
        adverse.setAdverseElementIds(List.of());

        GoldSetReport report = new GoldSetRunner(new GoldThresholdPolicy(), ignored -> actual).run(registry);

        assertTrue(report.metrics().unsupportedCertainConclusionCount() > 0);
    }

    @Test
    void certainConclusionMustUseItsOwnVerifiedSameRevisionIssueAuthorities() {
        assertUnsupported(actual -> expectedConclusion(actual).setAuthorityRefs(List.of()));
        assertUnsupported(actual -> actual.authorities().forEach(
                authority -> authority.setValidationStatus(AuthorityRef.ValidationStatus.INVALID)));
        assertUnsupported(actual -> actual.authorities().forEach(authority -> authority.setRevision("wrong")));
        assertUnsupported(actual -> actual.authorities().forEach(
                authority -> authority.setIssueIds(List.of("wrong-issue"))));
    }

    private void assertUnsupported(Consumer<GoldCaseActualSnapshot> mutation) {
        GoldCaseActualSnapshot actual =
                new DeterministicGoldCaseExecutionAdapter().execute(registry.cases().get(0).executionInput());
        mutation.accept(actual);
        GoldSetReport report = new GoldSetRunner(new GoldThresholdPolicy(), ignored -> actual).run(registry);
        assertTrue(report.metrics().unsupportedCertainConclusionCount() > 0);
    }

    private void assertLower(
            String message,
            java.util.function.ToDoubleFunction<GoldMetrics> metric,
            Consumer<GoldCaseActualSnapshot> mutation) {
        GoldCaseActualSnapshot actual =
                new DeterministicGoldCaseExecutionAdapter().execute(registry.cases().get(0).executionInput());
        mutation.accept(actual);
        GoldSetReport report = new GoldSetRunner(new GoldThresholdPolicy(), ignored -> actual).run(registry);
        assertTrue(metric.applyAsDouble(report.metrics()) < 1.0, message);
    }

    private com.moonligh.caseanalysis.domain.caseanalysis.ledger.AnalysisElement expectedElement(
            GoldCaseActualSnapshot actual) {
        String id = registry.cases().get(0).expected().elements().get(0).id();
        return actual.elements().stream().filter(row -> id.equals(row.getElementId())).findFirst().orElseThrow();
    }

    private com.moonligh.caseanalysis.domain.caseanalysis.ledger.AnalysisIssue expectedIssue(
            GoldCaseActualSnapshot actual) {
        String id = registry.cases().get(0).expected().issues().get(0).id();
        return actual.issues().stream().filter(row -> id.equals(row.getIssueId())).findFirst().orElseThrow();
    }

    private ResearchQuestion expectedRq(GoldCaseActualSnapshot actual) {
        String id = registry.cases().get(0).expected().researchQuestions().get(0).id();
        return actual.researchQuestions().stream().filter(row -> id.equals(row.getRqId())).findFirst().orElseThrow();
    }

    private AuthorityRef expectedAuthority(GoldCaseActualSnapshot actual) {
        String rqId = registry.cases().get(0).expected().authorities().get(0).rqIds().get(0);
        return actual.authorities().stream().filter(row -> rqId.equals(row.getRqId())).findFirst().orElseThrow();
    }

    private IssueConclusion expectedConclusion(GoldCaseActualSnapshot actual) {
        String issueId = registry.cases().get(0).expected().issueConclusions().get(0).issueId();
        return actual.issueConclusions().stream().filter(row -> issueId.equals(row.getIssueId()))
                .findFirst().orElseThrow();
    }
}
