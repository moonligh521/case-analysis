package com.moonligh.caseanalysis.infra.docparse;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class DefaultOcrRoutingPolicyTest {

    private final DefaultOcrRoutingPolicy policy = new DefaultOcrRoutingPolicy("dashscope", "secondary");

    @Test
    void tableOrMixedDoesNotForceSecondReadWhenImageQualityIsGood() {
        PageQualityProfile good = PageQualityProfile.builder()
                .pageNo(11)
                .blurScore(140.0)
                .contrastScore(0.45)
                .build();
        OcrRouteDecision table = policy.decide(good, NativeTextQualityScorer.Quality.EMPTY,
                PageLayoutKind.TABLE, PageRoute.IMAGE);
        OcrRouteDecision mixed = policy.decide(good, NativeTextQualityScorer.Quality.EMPTY,
                PageLayoutKind.MIXED, PageRoute.IMAGE);

        assertFalse(table.isRequireSecondRead(), "清晰表格页不应默认双引擎二读");
        assertFalse(mixed.isRequireSecondRead(), "清晰混排页不应默认双引擎二读");
        assertTrue(table.isEnableTable());
    }

    @Test
    void poorImageQualityStillRequestsSecondRead() {
        PageQualityProfile poor = PageQualityProfile.builder()
                .pageNo(1)
                .blurScore(20.0)
                .contrastScore(0.10)
                .build();
        OcrRouteDecision decision = policy.decide(poor, NativeTextQualityScorer.Quality.EMPTY,
                PageLayoutKind.PLAIN_TEXT, PageRoute.IMAGE);
        assertTrue(decision.isRequireSecondRead());
    }
}
