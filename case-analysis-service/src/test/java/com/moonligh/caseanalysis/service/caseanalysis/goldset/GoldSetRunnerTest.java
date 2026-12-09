package com.moonligh.caseanalysis.service.caseanalysis.goldset;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.fasterxml.jackson.databind.ObjectMapper;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class GoldSetRunnerTest {
    @TempDir Path temp;

    @Test
    void registryLoadsContractDisputeTwoAndThree() {
        GoldCaseLoader loader = new GoldCaseLoader(new ObjectMapper(), new GoldCaseSchemaValidator(new ObjectMapper()));
        GoldSetRegistry registry = GoldSetRegistry.fromClasspath(loader, "goldset");

        assertEquals(2, registry.cases().size());
        assertTrue(registry.cases().stream().anyMatch(row -> "contract-dispute-2".equals(row.caseId())));
        assertTrue(registry.cases().stream().anyMatch(row -> "contract-dispute-3".equals(row.caseId())));
    }

    @Test
    void executesMigratedInputThroughProductionAdapter() {
        GoldCaseLoader loader = new GoldCaseLoader(new ObjectMapper(), new GoldCaseSchemaValidator(new ObjectMapper()));
        GoldSetRegistry registry = GoldSetRegistry.fromClasspath(loader, "goldset");
        AtomicInteger calls = new AtomicInteger();
        AtomicReference<GoldCaseActualSnapshot> captured = new AtomicReference<>();
        GoldCaseExecutionPort production = new DeterministicGoldCaseExecutionAdapter();

        GoldSetReport report = new GoldSetRunner(new GoldThresholdPolicy(), goldCase -> {
            calls.incrementAndGet();
            GoldCaseActualSnapshot actual = production.execute(goldCase);
            captured.set(actual);
            return actual;
        }).run(registry);

        assertEquals(registry.cases().size(), calls.get());
        assertTrue(report.passed(), () -> report + "\nactual facts="
                + captured.get().facts().stream().map(row -> java.util.Arrays.asList(
                        row.getCaseFactId(), row.getSessionId(), row.getSubject(),
                        row.getPredicate(), row.getObject(), row.getTime(), row.getAmount(),
                        row.getUnit(), row.getStatus(), row.getRevision())).toList()
                + "\nactual conclusions="
                + captured.get().issueConclusions().stream().map(row -> List.of(
                        row.getConclusionId(), row.getIssueId(), row.getAuthorityRefs(),
                        row.getCounterAuthorityRefs(), row.getEvidenceGapIds(), row.getConditions())).toList()
                + "\nactual p11 codes=" + captured.get().p11Findings().stream()
                        .filter(row -> row.severity().name().equals("BLOCKER"))
                        .map(row -> row.code()).distinct().toList()
                + "\nactual gaps=" + captured.get().evidenceGaps().stream().map(row -> List.of(
                        row.getRowId(), row.getPropositionId(), row.getElementIds(),
                        row.getGap(), row.getAction(), row.getPriority())).toList());
        assertFalse(report.businessReleaseEligible());
        assertEquals("BUSINESS_RELEASE_NOT_MET", report.releaseCode());
    }

    @Test
    void mutatingProductionOutputLowersScoreAndFailsGate() {
        GoldCaseLoader loader = new GoldCaseLoader(new ObjectMapper(), new GoldCaseSchemaValidator(new ObjectMapper()));
        GoldSetRegistry registry = GoldSetRegistry.fromClasspath(loader, "goldset");
        GoldCaseExecutionPort production = new DeterministicGoldCaseExecutionAdapter();

        GoldSetReport report = new GoldSetRunner(
                new GoldThresholdPolicy(),
                goldCase -> production.execute(goldCase).withoutElements()).run(registry);

        assertFalse(report.passed());
        if (report.metrics() != null) assertTrue(report.metrics().p03ElementRecall() < 1.0);
    }

    @Test
    void faultsInP02IssuesGapsAndP11CannotPreserveEngineeringPass() {
        GoldCaseLoader loader = new GoldCaseLoader(new ObjectMapper(), new GoldCaseSchemaValidator(new ObjectMapper()));
        GoldSetRegistry registry = GoldSetRegistry.fromClasspath(loader, "goldset");
        GoldCaseActualSnapshot actual =
                new DeterministicGoldCaseExecutionAdapter().execute(registry.cases().get(0).executionInput());

        List<GoldCaseActualSnapshot> faults = List.of(
                copy(actual, List.of(), actual.issues(), actual.evidenceGaps(), actual.p11Findings()),
                copy(actual, actual.p02Candidates(), List.of(), actual.evidenceGaps(), actual.p11Findings()),
                copy(actual, actual.p02Candidates(), actual.issues(), List.of(), actual.p11Findings()),
                copy(actual, actual.p02Candidates(), actual.issues(), actual.evidenceGaps(), List.of()));

        faults.forEach(fault -> assertFalse(
                new GoldSetRunner(new GoldThresholdPolicy(), ignored -> fault).run(registry).passed()));
    }

    @Test
    void duplicateCaseIdsFailClosed() throws Exception {
        String json = GoldCaseSchemaValidatorTest.validCase().toString();
        Path first = Files.writeString(temp.resolve("one.json"), json);
        Path second = Files.writeString(temp.resolve("two.json"), json);
        GoldCaseLoader loader = new GoldCaseLoader(new ObjectMapper(), new GoldCaseSchemaValidator(new ObjectMapper()));

        assertThrows(IllegalArgumentException.class, () -> GoldSetRegistry.fromPaths(loader, List.of(first, second)));
    }

    @Test
    void executionExceptionFailsEngineeringRun() throws Exception {
        CaseAnalysisGoldCase goldCase =
                new ObjectMapper().convertValue(GoldCaseSchemaValidatorTest.validCase(), CaseAnalysisGoldCase.class);
        GoldSetRunner runner = new GoldSetRunner(new GoldThresholdPolicy(), ignored -> {
            throw new IllegalStateException("boom");
        });

        GoldSetReport report = runner.run(new GoldSetRegistry(List.of(goldCase)));

        assertFalse(report.passed());
        assertEquals("EVALUATOR_ERROR", report.releaseCode());
    }

    private static GoldCaseActualSnapshot copy(
            GoldCaseActualSnapshot source,
            List<com.moonligh.caseanalysis.service.p01p02.MaterialFieldCandidate> p02,
            List<com.moonligh.caseanalysis.domain.caseanalysis.ledger.AnalysisIssue> issues,
            List<com.moonligh.caseanalysis.domain.caseanalysis.ledger.EvidenceMatrixRow> gaps,
            List<com.moonligh.caseanalysis.service.caseanalysis.quality.p11.P11QualityIssue> p11) {
        return new GoldCaseActualSnapshot(
                source.p01Anchors(), p02, source.facts(), source.propositions(),
                source.elements(), issues, source.researchQuestions(), source.authorities(),
                source.issueConclusions(), gaps, p11);
    }
}
