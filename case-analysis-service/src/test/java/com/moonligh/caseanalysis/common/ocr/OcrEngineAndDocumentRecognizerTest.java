package com.moonligh.caseanalysis.common.ocr;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.moonligh.caseanalysis.common.core.exception.LegalAiException;
import java.nio.charset.StandardCharsets;
import java.util.List;
import org.junit.jupiter.api.Test;

class OcrEngineAndDocumentRecognizerTest {

    private final InMemoryOcrEngine engine = new InMemoryOcrEngine();
    private final DocumentRecognizer recognizer = new DefaultDocumentRecognizer();

    @Test
    void engineReturnsStubbedPageWithoutInventingCoordinates() {
        OcrEngineResult stub = new OcrEngineResult(
                "memory",
                OcrStatus.SUCCEEDED,
                "采购合同书",
                List.of(new OcrBlock("b1", 1, "LINE", "采购合同书", OcrBox.empty(), 0.93, 1)),
                0.93,
                12L);
        engine.enqueue("att-1", 1, stub);

        OcrEngineResult result = engine.recognize(new OcrEngineRequest(
                "att-1", 1, "png".getBytes(StandardCharsets.UTF_8), "image/png", false, false));

        assertEquals("采购合同书", result.text());
        assertEquals(0.93, result.confidence());
        assertEquals(0.0, result.blocks().get(0).box().width());
        assertEquals("memory", engine.engineCode());
    }

    @Test
    void missingStubFailsClosed() {
        LegalAiException ex = assertThrows(
                LegalAiException.class,
                () -> engine.recognize(new OcrEngineRequest("missing", 1, new byte[] {1}, "image/png", false, false)));
        assertEquals("OCR_NOT_STUBBED", ex.getErrorCode());
    }

    @Test
    void recognizerAssemblesPagesAndMetricsWithoutP02Types() {
        OcrPage page = new OcrPage(
                1,
                OcrStatus.SUCCEEDED,
                "催款项目信息表",
                0.88,
                List.of(),
                List.of(new OcrTable(1, "|催款|金额|", 0.88)));
        OcrArtifact artifact = recognizer.recognize(new DocumentRecognizeCommand(
                "xlsx-1", "v1", "hash-xlsx", List.of(page), 1, 1, 40L, false));

        assertEquals("xlsx-1", artifact.attachmentId());
        assertEquals("v1", artifact.revision());
        assertEquals(OcrStatus.SUCCEEDED, artifact.status());
        assertEquals(1, artifact.metrics().pageTotal());
        assertEquals(1, artifact.metrics().tableCount());
        assertEquals(0.88, artifact.metrics().meanConfidence());
        assertEquals("com.moonligh.caseanalysis.common.ocr", OcrArtifact.class.getPackageName());
        assertFalse(OcrArtifact.class.getPackageName().contains("caseanalysis"));
    }

    @Test
    void mixedPageStatusIsPartial() {
        OcrArtifact artifact = recognizer.recognize(new DocumentRecognizeCommand(
                "att",
                "v1",
                "h",
                List.of(
                        new OcrPage(1, OcrStatus.SUCCEEDED, "ok", 0.9, List.of(), List.of()),
                        new OcrPage(2, OcrStatus.FAILED, "", null, List.of(), List.of())),
                2,
                1,
                8L,
                true));
        assertEquals(OcrStatus.PARTIAL, artifact.status());
        assertEquals(2, artifact.metrics().pageTotal());
        assertEquals(1, artifact.metrics().pageSuccess());
        assertTrue(artifact.metrics().cacheHit());
    }
}
