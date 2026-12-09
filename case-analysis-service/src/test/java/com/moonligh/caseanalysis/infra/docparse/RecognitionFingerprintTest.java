package com.moonligh.caseanalysis.infra.docparse;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.moonligh.caseanalysis.infra.ocr.OcrProperties;
import org.junit.jupiter.api.Test;

class RecognitionFingerprintTest {

    @Test
    void differentModelProducesDifferentCacheKey() {
        OcrProperties a = baseProps();
        a.setModel("qwen-vl-max");
        OcrProperties b = baseProps();
        b.setModel("qwen-vl-plus");
        String ka = RecognitionFingerprint.cacheKey("abcHash", a);
        String kb = RecognitionFingerprint.cacheKey("abcHash", b);
        assertNotEquals(ka, kb);
        assertTrue(ka.contains("qwen-vl-max"));
        assertTrue(kb.contains("qwen-vl-plus"));
    }

    @Test
    void differentPromptVersionProducesDifferentCacheKey() {
        OcrProperties a = baseProps();
        a.setRecognizePromptVersion("ocr-prompt-v1");
        OcrProperties b = baseProps();
        b.setRecognizePromptVersion("ocr-prompt-v2");
        assertNotEquals(
                RecognitionFingerprint.cacheKey("abcHash", a),
                RecognitionFingerprint.cacheKey("abcHash", b));
    }

    @Test
    void differentLayoutVersionProducesDifferentCacheKey() {
        OcrProperties a = baseProps();
        a.setLayoutVersion("layout-v1");
        OcrProperties b = baseProps();
        b.setLayoutVersion("layout-strat-v2");
        assertNotEquals(
                RecognitionFingerprint.cacheKey("abcHash", a),
                RecognitionFingerprint.cacheKey("abcHash", b));
    }

    @Test
    void emptyHashYieldsEmptyKey() {
        assertTrue(RecognitionFingerprint.cacheKey("  ", baseProps()).isEmpty());
        assertFalse(RecognitionFingerprint.cacheKey("x", baseProps()).isEmpty());
    }

    private static OcrProperties baseProps() {
        OcrProperties p = new OcrProperties();
        p.setRecognizePipelineVersion("v2-e6");
        p.setProvider("dashscope");
        p.setModel("qwen-vl-max");
        p.setRecognizePromptVersion("ocr-prompt-v1");
        p.setLayoutVersion("layout-v1");
        return p;
    }
}
