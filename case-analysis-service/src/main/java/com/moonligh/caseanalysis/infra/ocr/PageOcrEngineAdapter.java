package com.moonligh.caseanalysis.infra.ocr;

import com.moonligh.caseanalysis.common.ocr.OcrBlock;
import com.moonligh.caseanalysis.common.ocr.OcrBox;
import com.moonligh.caseanalysis.common.ocr.OcrEngine;
import com.moonligh.caseanalysis.common.ocr.OcrEngineRequest;
import com.moonligh.caseanalysis.common.ocr.OcrEngineResult;
import com.moonligh.caseanalysis.common.ocr.OcrStatus;
import com.moonligh.caseanalysis.infra.docparse.OcrTextBlock;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

/**
 * 把现有 {@link PageOcrEngine} 接到 common-ocr SPI。供应商客户端仍留在 service。
 */
public final class PageOcrEngineAdapter implements OcrEngine {

    private final PageOcrEngine delegate;

    public PageOcrEngineAdapter(PageOcrEngine delegate) {
        this.delegate = Objects.requireNonNull(delegate, "delegate");
    }

    @Override
    public String engineCode() {
        return delegate.engineCode();
    }

    @Override
    public boolean available() {
        return delegate.available();
    }

    @Override
    public OcrEngineResult recognize(OcrEngineRequest request) {
        Objects.requireNonNull(request, "request");
        PageOcrResult result = delegate.recognize(OcrRequest.builder()
                .attachmentId(request.attachmentId())
                .pageNo(request.pageNo())
                .image(request.image())
                .mimeType(request.mimeType())
                .needCoordinates(request.needCoordinates())
                .needTableStructure(request.needTableStructure())
                .build());
        return toResult(result, request.pageNo());
    }

    static OcrEngineResult toResult(PageOcrResult result, int pageNo) {
        if (result == null) {
            return new OcrEngineResult("", OcrStatus.EMPTY, "", List.of(), null, 0L);
        }
        return new OcrEngineResult(
                result.getEngine(),
                mapStatus(result.getStatus()),
                firstNonBlank(result.getRawText(), result.getMarkdown()),
                mapBlocks(result.getBlocks(), pageNo),
                result.getEngineConfidence(),
                result.getElapsedMs());
    }

    private static OcrStatus mapStatus(OcrRunStatus status) {
        if (status == null) {
            return OcrStatus.EMPTY;
        }
        return switch (status) {
            case SUCCESS -> OcrStatus.SUCCEEDED;
            case EMPTY -> OcrStatus.EMPTY;
            case FAILED, UNAVAILABLE -> OcrStatus.FAILED;
        };
    }

    private static List<OcrBlock> mapBlocks(List<OcrTextBlock> blocks, int pageNo) {
        if (blocks == null || blocks.isEmpty()) {
            return List.of();
        }
        List<OcrBlock> mapped = new ArrayList<>(blocks.size());
        for (OcrTextBlock block : blocks) {
            mapped.add(new OcrBlock(
                    block.getBlockId(),
                    block.getPageNo() > 0 ? block.getPageNo() : pageNo,
                    block.getType(),
                    firstNonBlank(block.getNormalizedText(), block.getRawText()),
                    block.getBbox() == null
                            ? OcrBox.empty()
                            : new OcrBox(
                                    block.getBbox().getX(),
                                    block.getBbox().getY(),
                                    block.getBbox().getWidth(),
                                    block.getBbox().getHeight(),
                                    block.getBbox().getPageWidth(),
                                    block.getBbox().getPageHeight()),
                    block.getRecognitionConfidence() != null
                            ? block.getRecognitionConfidence()
                            : block.getDetectionConfidence(),
                    block.getReadingOrder()));
        }
        return mapped;
    }

    private static String firstNonBlank(String primary, String fallback) {
        if (primary != null && !primary.isBlank()) {
            return primary;
        }
        return fallback == null ? "" : fallback;
    }
}
