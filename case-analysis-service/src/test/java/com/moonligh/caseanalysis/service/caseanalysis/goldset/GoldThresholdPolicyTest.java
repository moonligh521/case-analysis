package com.moonligh.caseanalysis.service.caseanalysis.goldset;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import org.junit.jupiter.api.Test;

class GoldThresholdPolicyTest {
    @Test
    void unexpectedBlockerAlwaysFailsEngineeringThresholds() {
        GoldSetReport report = new GoldThresholdPolicy().evaluate(
                GoldMetrics.passing().withUnexpectedP11BlockerCount(1), 40);
        assertFalse(report.passed());
        assertTrue(report.failures().contains("P11_UNEXPECTED_BLOCKER"));
    }

    private final GoldThresholdPolicy policy = new GoldThresholdPolicy();

    @Test
    void fewerThanFortyCasesCannotBeBusinessReleaseEligible() {
        GoldSetReport report = policy.evaluate(GoldMetrics.passing(), 1);

        assertTrue(report.passed());
        assertFalse(report.businessReleaseEligible());
        assertEquals("BUSINESS_RELEASE_NOT_MET", report.releaseCode());
    }

    @Test
    void anyMissedP11BlockerFailsEngineeringGate() {
        GoldMetrics metrics = GoldMetrics.passing().withP11BlockerRecall(0.99);

        GoldSetReport report = policy.evaluate(metrics, 40);

        assertFalse(report.passed());
        assertFalse(report.businessReleaseEligible());
        assertEquals("ENGINEERING_THRESHOLDS_NOT_MET", report.releaseCode());
    }

    @Test
    void rejectsAmbiguousMetricDenominator() {
        assertThrows(
                IllegalArgumentException.class,
                () -> policy.evaluate(GoldMetrics.passing().withDenominatorsComplete(false), 40));
    }

    @Test
    void everyFrozenRatioBoundaryPassesExactlyAndFailsImmediatelyBelow() {
        GoldMetrics exact = metrics(.95, .90, .90, .90, .90, .05, .90, 1.0);
        assertTrue(policy.evaluate(exact, 40).passed());

        List<GoldMetrics> below = List.of(
                metrics(Math.nextDown(.95), .90, .90, .90, .90, .05, .90, 1),
                metrics(.95, Math.nextDown(.90), .90, .90, .90, .05, .90, 1),
                metrics(.95, .90, Math.nextDown(.90), .90, .90, .05, .90, 1),
                metrics(.95, .90, .90, Math.nextDown(.90), .90, .05, .90, 1),
                metrics(.95, .90, .90, .90, Math.nextDown(.90), .05, .90, 1),
                metrics(.95, .90, .90, .90, .90, Math.nextUp(.05), .90, 1),
                metrics(.95, .90, .90, .90, .90, .05, Math.nextDown(.90), 1),
                metrics(.95, .90, .90, .90, .90, .05, .90, Math.nextDown(1.0)));
        below.forEach(value -> assertFalse(policy.evaluate(value, 40).passed(), value.toString()));
    }

    @Test
    void zeroCountBoundariesAreExactAndOptionalNaDoesNotLiftFailure() {
        GoldMetrics pollution = new GoldMetrics(
                .95, .90, .90, 1, .90, 1, .90, .05, 1, 1, 1, 0, .90, 1, true,
                List.of("OPTIONAL_CASE_AUTHORITY"));
        assertFalse(policy.evaluate(pollution, 40).passed());

        GoldMetrics unsupported = new GoldMetrics(
                .95, .90, .90, 1, .90, 0, .90, .05, 1, 1, 1, 1, .90, 1, true, List.of());
        assertFalse(policy.evaluate(unsupported, 40).passed());
    }

    @Test
    void canonicalTopologyDimensionsFailBelowNinetyPercent() {
        for (GoldMetrics metrics : List.of(
                new GoldMetrics(.95, .90, .90, .89, .90, 0, .90, .05, 1, 1, 1, 0, .90, 1, true, List.of()),
                new GoldMetrics(.95, .90, .90, 1, .90, 0, .90, .05, .89, 1, 1, 0, .90, 1, true, List.of()),
                new GoldMetrics(.95, .90, .90, 1, .90, 0, .90, .05, 1, .89, 1, 0, .90, 1, true, List.of()),
                new GoldMetrics(.95, .90, .90, 1, .90, 0, .90, .05, 1, 1, .89, 0, .90, 1, true, List.of()))) {
            assertFalse(policy.evaluate(metrics, 40).passed(), metrics.toString());
        }
    }

    private static GoldMetrics metrics(
            double p01, double p02, double facts, double elements, double issues,
            double falseActivation, double gaps, double p11) {
        return new GoldMetrics(
                p01, p02, facts, 1, elements, 0, issues, falseActivation,
                1, 1, 1, 0, gaps, p11, true, List.of());
    }
}
