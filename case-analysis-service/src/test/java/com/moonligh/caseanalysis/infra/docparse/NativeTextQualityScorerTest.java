package com.moonligh.caseanalysis.infra.docparse;

import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.api.Test;

class NativeTextQualityScorerTest {

    @Test
    void emptyAndGood() {
        assertEquals(NativeTextQualityScorer.Quality.EMPTY, NativeTextQualityScorer.score("  ", 40, 8));
        String good = "Plaintiff claims payment of goods CNY 50000 and all litigation costs in this case.";
        assertEquals(NativeTextQualityScorer.Quality.GOOD, NativeTextQualityScorer.score(good, 40, 8));
    }

    @Test
    void poorWhenReplacementHeavy() {
        String poor = "\uFFFD".repeat(50) + "ab";
        assertEquals(NativeTextQualityScorer.Quality.POOR, NativeTextQualityScorer.score(poor, 40, 8));
    }

    @Test
    void watermarkOnlyCountsAsEmpty() {
        assertEquals(
                NativeTextQualityScorer.Quality.EMPTY,
                NativeTextQualityScorer.score("扫描全能王 Created\n扫描全能王", 40, 8));
    }

    @Test
    void watermarkPlusBodyStillScoresBody() {
        String body =
                "本合同自签订之日起生效，甲乙双方应全面履行权利与义务，并就争议解决与送达条款作出明确约定共计超过四十字。";
        String t = "扫描全能王 Created\n" + body;
        assertEquals(NativeTextQualityScorer.Quality.GOOD, NativeTextQualityScorer.score(t, 40, 8));
    }
}
