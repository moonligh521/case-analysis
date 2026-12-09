package com.moonligh.caseanalysis.infra.caeval;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

class LawyerEvalTrustResolverTest {

    @Test
    void redWhenHardFail() {
        var r = LawyerEvalTrustResolver.resolve(
                List.of("d1_2"), Map.of("d1_2", 0), List.of(Map.of("code", "d1_2", "hardFail", true, "maxScore", 5)), 1.0);
        assertEquals(LawyerEvalTrustResolver.Level.RED, r.level());
        assertTrue(r.signals().stream().anyMatch(s -> s.contains("d1_2")));
    }

    @Test
    void yellowWhenLowAnchorCoverage() {
        var r = LawyerEvalTrustResolver.resolve(List.of(), Map.of("d1_1", 5), List.of(), 0.2);
        assertEquals(LawyerEvalTrustResolver.Level.YELLOW, r.level());
    }

    @Test
    void greenWhenClean() {
        var r = LawyerEvalTrustResolver.resolve(List.of(), Map.of("d1_1", 5), List.of(), 0.9);
        assertEquals(LawyerEvalTrustResolver.Level.GREEN, r.level());
    }
}
