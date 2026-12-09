package com.moonligh.caseanalysis.common.ocr;

import java.util.List;
import java.util.Objects;

/**
 * 不可变 OCR 工件。只描述识别结果，不含材料总结或组案结论。
 */
public record OcrArtifact(
        String attachmentId,
        String revision,
        String sourceHash,
        OcrStatus status,
        List<OcrPage> pages,
        RecognitionMetrics metrics) {

    public OcrArtifact {
        Objects.requireNonNull(attachmentId, "attachmentId");
        revision = revision == null ? "" : revision;
        sourceHash = sourceHash == null ? "" : sourceHash;
        status = status == null ? OcrStatus.EMPTY : status;
        pages = pages == null ? List.of() : List.copyOf(pages);
        metrics = metrics == null
                ? RecognitionMetrics.fromPages(pages, pages.size(), null, null, false)
                : metrics;
    }

    public OcrPage page(int pageNo) {
        return pages.stream()
                .filter(page -> page.pageNo() == pageNo)
                .findFirst()
                .orElseThrow(() -> new IllegalArgumentException("missing page " + pageNo));
    }
}
