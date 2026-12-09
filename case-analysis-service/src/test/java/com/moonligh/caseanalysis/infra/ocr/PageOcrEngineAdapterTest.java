package com.moonligh.caseanalysis.infra.ocr;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.moonligh.caseanalysis.common.ocr.OcrEngine;
import com.moonligh.caseanalysis.common.ocr.OcrEngineRequest;
import com.moonligh.caseanalysis.common.ocr.OcrEngineResult;
import com.moonligh.caseanalysis.common.ocr.OcrStatus;
import com.moonligh.caseanalysis.infra.docparse.OcrTextBlock;
import java.nio.charset.StandardCharsets;
import java.util.List;
import org.junit.jupiter.api.Test;

class PageOcrEngineAdapterTest {

    @Test
    void adaptsExistingPageEngineWithoutChangingTextOrConfidence() {
        PageOcrEngine delegate = new PageOcrEngine() {
            @Override
            public String engineCode() {
                return "dashscope";
            }

            @Override
            public boolean available() {
                return true;
            }

            @Override
            public OcrEngineCapabilities capabilities() {
                return OcrEngineCapabilities.builder().coordinates(true).tableStructure(true).build();
            }

            @Override
            public PageOcrResult recognize(OcrRequest request) {
                return PageOcrResult.builder()
                        .engine("dashscope")
                        .status(OcrRunStatus.SUCCESS)
                        .rawText("采购合同书")
                        .engineConfidence(0.91)
                        .elapsedMs(9L)
                        .blocks(List.of(OcrTextBlock.builder()
                                .blockId("b1")
                                .pageNo(request.getPageNo())
                                .type("LINE")
                                .rawText("采购合同书")
                                .recognitionConfidence(0.91)
                                .build()))
                        .build();
            }
        };

        OcrEngine adapter = new PageOcrEngineAdapter(delegate);
        OcrEngineResult result = adapter.recognize(new OcrEngineRequest(
                "att-1", 3, "img".getBytes(StandardCharsets.UTF_8), "image/png", true, false));

        assertEquals("dashscope", adapter.engineCode());
        assertTrue(adapter.available());
        assertEquals(OcrStatus.SUCCEEDED, result.status());
        assertEquals("采购合同书", result.text());
        assertEquals(0.91, result.confidence());
        assertEquals(1, result.blocks().size());
        assertEquals(3, result.blocks().get(0).pageNo());
    }
}
