package com.moonligh.caseanalysis.infra.docparse;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class OcrSecondReadGateTest {

    @Test
    void dashscopePrimaryDoesNotWaitForPaddleJustBecauseTokenExists() {
        assertFalse(PageOcrExecutor.crossEngineSecondReadAvailable(false, false, true, true));
    }

    @Test
    void paddlePrimaryCanFallBackToVision() {
        assertTrue(PageOcrExecutor.crossEngineSecondReadAvailable(true, true, true, true));
    }

    @Test
    void paddleProviderCanUseVisionOrPaddlePair() {
        assertTrue(PageOcrExecutor.crossEngineSecondReadAvailable(false, true, true, true));
        assertFalse(PageOcrExecutor.crossEngineSecondReadAvailable(false, true, true, false));
    }
}
