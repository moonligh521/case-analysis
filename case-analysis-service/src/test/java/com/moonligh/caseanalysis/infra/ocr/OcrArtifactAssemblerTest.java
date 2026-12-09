package com.moonligh.caseanalysis.infra.ocr;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.moonligh.caseanalysis.common.ocr.OcrArtifact;
import com.moonligh.caseanalysis.common.ocr.OcrStatus;
import com.moonligh.caseanalysis.infra.docparse.OcrTextBlock;
import com.moonligh.caseanalysis.infra.docparse.PageRecognizeStatus;
import com.moonligh.caseanalysis.infra.docparse.RecognitionResult;
import com.moonligh.caseanalysis.infra.docparse.RecognizeJobStatus;
import com.moonligh.caseanalysis.infra.docparse.RecognizedPage;
import java.util.List;
import org.junit.jupiter.api.Test;

class OcrArtifactAssemblerTest {

    private final OcrArtifactAssembler assembler = new OcrArtifactAssembler();

    @Test
    void mapsPartialPagesAndPreservesConfidence() {
        RecognitionResult result = RecognitionResult.builder()
                .fileName("mixed.pdf")
                .contentHash("h1")
                .status(RecognizeJobStatus.PARTIAL)
                .pageTotal(2)
                .pageSuccess(1)
                .pages(List.of(
                        RecognizedPage.builder()
                                .pageNo(1)
                                .status(PageRecognizeStatus.SUCCESS)
                                .ocrText("可见文本")
                                .ocrConfidence(0.81)
                                .blocks(List.of(OcrTextBlock.builder()
                                        .blockId("b1")
                                        .pageNo(1)
                                        .type("LINE")
                                        .rawText("可见文本")
                                        .recognitionConfidence(0.81)
                                        .build()))
                                .build(),
                        RecognizedPage.builder()
                                .pageNo(2)
                                .status(PageRecognizeStatus.UNREADABLE)
                                .ocrText("")
                                .build()))
                .ocrElapsedMs(30L)
                .ocrCacheHit(false)
                .build();

        OcrArtifact artifact = assembler.fromRecognition("att-mix", "rev-1", result);

        assertEquals("att-mix", artifact.attachmentId());
        assertEquals("rev-1", artifact.revision());
        assertEquals("h1", artifact.sourceHash());
        assertEquals(OcrStatus.PARTIAL, artifact.status());
        assertEquals(2, artifact.metrics().pageTotal());
        assertEquals(1, artifact.metrics().pageSuccess());
        assertEquals(0.81, artifact.page(1).confidence());
        assertEquals("可见文本", artifact.page(1).text());
        assertEquals(OcrStatus.FAILED, artifact.page(2).status());
        assertEquals(1, artifact.page(1).blocks().size());
    }

    @Test
    void usesNativeTextWhenOcrTextMissing() {
        RecognitionResult result = RecognitionResult.builder()
                .fileName("plain.txt")
                .contentHash("h2")
                .status(RecognizeJobStatus.SUCCESS)
                .pageTotal(1)
                .pageSuccess(1)
                .pages(List.of(RecognizedPage.builder()
                        .pageNo(1)
                        .status(PageRecognizeStatus.SUCCESS)
                        .nativeText("原生正文")
                        .ocrConfidence(1.0)
                        .build()))
                .build();

        OcrArtifact artifact = assembler.fromRecognition("txt-1", "v1", result);
        assertEquals("原生正文", artifact.page(1).text());
        assertTrue(artifact.page(1).tables().isEmpty());
    }
}
