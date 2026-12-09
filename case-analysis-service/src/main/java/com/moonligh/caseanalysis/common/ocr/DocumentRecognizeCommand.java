package com.moonligh.caseanalysis.common.ocr;

import java.util.List;

/** 将已识别页组装为不可变 OCR 工件；不调用材料总结。 */
public record DocumentRecognizeCommand(
        String attachmentId,
        String revision,
        String sourceHash,
        List<OcrPage> pages,
        Integer pageTotal,
        Integer pageSuccess,
        Long elapsedMs,
        boolean cacheHit) {

    public DocumentRecognizeCommand {
        pages = pages == null ? List.of() : List.copyOf(pages);
    }
}
