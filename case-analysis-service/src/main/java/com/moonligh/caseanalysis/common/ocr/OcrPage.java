package com.moonligh.caseanalysis.common.ocr;

import java.util.List;

/** 单页 OCR 输出。 */
public record OcrPage(
        int pageNo,
        OcrStatus status,
        String text,
        Double confidence,
        List<OcrBlock> blocks,
        List<OcrTable> tables) {

    public OcrPage {
        status = status == null ? OcrStatus.EMPTY : status;
        text = text == null ? "" : text;
        blocks = blocks == null ? List.of() : List.copyOf(blocks);
        tables = tables == null ? List.of() : List.copyOf(tables);
    }
}
