package com.moonligh.caseanalysis.infra.ocr;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class PaddleModelResolverTest {

    @Test
    void usesPaddleDefaultWhenConfiguredModelIsDashScope() {
        OcrProperties props = new OcrProperties();
        props.setModel("qwen3.8-max");
        props.getPaddle().setModel("PaddleOCR-VL-1.6");
        assertEquals("PaddleOCR-VL-1.6", PaddleAiStudioOcrClient.resolvePaddleModel(props));
    }

    @Test
    void keepsExplicitPaddleModelOnRootWhenLooksLikePaddle() {
        OcrProperties props = new OcrProperties();
        props.setModel("PaddleOCR-VL-1.5");
        assertTrue(PaddleAiStudioOcrClient.resolvePaddleModel(props).startsWith("PaddleOCR"));
    }
}
