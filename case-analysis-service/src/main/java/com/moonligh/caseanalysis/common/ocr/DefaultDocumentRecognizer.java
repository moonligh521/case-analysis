package com.moonligh.caseanalysis.common.ocr;

import java.util.List;
import java.util.Objects;

/** 默认文件识别器：聚合页状态与指标，不调用 P02。 */
public final class DefaultDocumentRecognizer implements DocumentRecognizer {

    @Override
    public OcrArtifact recognize(DocumentRecognizeCommand command) {
        Objects.requireNonNull(command, "command");
        List<OcrPage> pages = command.pages();
        return new OcrArtifact(
                command.attachmentId(),
                command.revision(),
                command.sourceHash(),
                aggregateStatus(pages),
                pages,
                RecognitionMetrics.fromPages(
                        pages,
                        command.pageTotal(),
                        command.pageSuccess(),
                        command.elapsedMs(),
                        command.cacheHit()));
    }

    static OcrStatus aggregateStatus(List<OcrPage> pages) {
        if (pages == null || pages.isEmpty()) {
            return OcrStatus.EMPTY;
        }
        long succeeded = pages.stream().filter(page -> page.status() == OcrStatus.SUCCEEDED).count();
        long failed = pages.stream().filter(page -> page.status() == OcrStatus.FAILED).count();
        if (succeeded == pages.size()) {
            return OcrStatus.SUCCEEDED;
        }
        if (failed == pages.size() || succeeded == 0) {
            return OcrStatus.FAILED;
        }
        return OcrStatus.PARTIAL;
    }
}
