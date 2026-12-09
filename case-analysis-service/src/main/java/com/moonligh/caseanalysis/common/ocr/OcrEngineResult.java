package com.moonligh.caseanalysis.common.ocr;

import java.util.List;

/** 页级 OCR 引擎原始输出。 */
public record OcrEngineResult(
        String engine,
        OcrStatus status,
        String text,
        List<OcrBlock> blocks,
        Double confidence,
        long elapsedMs) {

    public OcrEngineResult {
        engine = engine == null ? "" : engine;
        status = status == null ? OcrStatus.EMPTY : status;
        text = text == null ? "" : text;
        blocks = blocks == null ? List.of() : List.copyOf(blocks);
    }
}
