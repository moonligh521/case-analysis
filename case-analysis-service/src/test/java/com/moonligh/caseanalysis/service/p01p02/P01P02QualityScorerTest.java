package com.moonligh.caseanalysis.service.p01p02;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class P01P02QualityScorerTest {

    private final P01P02QualityScorer scorer = new P01P02QualityScorer();

    @Test
    void missingMaterialsDoNotLowerAiQualityScore() {
        P01P02QualityScorer.ScoreCard card = scorer.score(P01P02QualityScorer.EvalSample.builder()
                .fieldF1(0.92)
                .locatorAccuracy(1.0)
                .calibrationScore(0.9)
                .riskF1(0.88)
                .stateMachineScore(1.0)
                .highConfidenceErrors(0)
                .factUpgradeErrors(0)
                .materialCompleteness(0.2)
                .build());
        assertTrue(card.aiQualityScore() >= 85);
        assertEquals(20, card.materialCompletenessScore());
        assertTrue(card.passed());
    }

    @Test
    void highConfidenceErrorCapsScoreAt70() {
        P01P02QualityScorer.ScoreCard card = scorer.score(P01P02QualityScorer.EvalSample.builder()
                .fieldF1(1.0)
                .locatorAccuracy(1.0)
                .calibrationScore(1.0)
                .riskF1(1.0)
                .stateMachineScore(1.0)
                .highConfidenceErrors(1)
                .factUpgradeErrors(0)
                .materialCompleteness(1.0)
                .build());
        assertEquals(70, card.aiQualityScore());
        assertTrue(card.hardDefects().contains("HIGH_CONFIDENCE_ERROR"));
        assertTrue(!card.passed());
    }
}
