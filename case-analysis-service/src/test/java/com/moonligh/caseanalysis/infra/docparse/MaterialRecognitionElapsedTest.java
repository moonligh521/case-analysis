package com.moonligh.caseanalysis.infra.docparse;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class MaterialRecognitionElapsedTest {

    @Test
    void stampElapsedWritesWallClockAndCacheFlag() {
        RecognitionResult raw = RecognitionResult.builder()
                .fileName("采购合同.pdf")
                .status(RecognizeJobStatus.SUCCESS)
                .pageTotal(36)
                .build();
        long started = System.currentTimeMillis() - 1250;
        RecognitionResult stamped = MaterialRecognitionService.stampElapsed(raw, started, false);
        assertTrue(stamped.getOcrElapsedMs() >= 1250);
        assertFalse(stamped.getOcrCacheHit());
        assertEquals("采购合同.pdf", stamped.getFileName());
    }

    @Test
    void stampElapsedMarksCacheHit() {
        RecognitionResult stamped = MaterialRecognitionService.stampElapsed(
                RecognitionResult.builder().fileName("a.pdf").build(), System.currentTimeMillis(), true);
        assertTrue(stamped.getOcrCacheHit());
        assertTrue(stamped.getOcrElapsedMs() >= 0);
    }
}
