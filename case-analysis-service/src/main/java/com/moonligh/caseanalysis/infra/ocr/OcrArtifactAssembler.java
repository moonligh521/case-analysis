package com.moonligh.caseanalysis.infra.ocr;

import com.moonligh.caseanalysis.common.ocr.DefaultDocumentRecognizer;
import com.moonligh.caseanalysis.common.ocr.DocumentRecognizeCommand;
import com.moonligh.caseanalysis.common.ocr.DocumentRecognizer;
import com.moonligh.caseanalysis.common.ocr.OcrArtifact;
import com.moonligh.caseanalysis.common.ocr.OcrBlock;
import com.moonligh.caseanalysis.common.ocr.OcrBox;
import com.moonligh.caseanalysis.common.ocr.OcrPage;
import com.moonligh.caseanalysis.common.ocr.OcrStatus;
import com.moonligh.caseanalysis.common.ocr.OcrTable;
import com.moonligh.caseanalysis.infra.docparse.BoundingBox;
import com.moonligh.caseanalysis.infra.docparse.OcrTextBlock;
import com.moonligh.caseanalysis.infra.docparse.PageElement;
import com.moonligh.caseanalysis.infra.docparse.PageLayoutKind;
import com.moonligh.caseanalysis.infra.docparse.PageRecognizeStatus;
import com.moonligh.caseanalysis.infra.docparse.RecognitionResult;
import com.moonligh.caseanalysis.infra.docparse.RecognizedPage;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

/**
 * 把现有 {@link RecognitionResult} 映射为 common-ocr 工件。不改 HTTP 字段，不调用 P02。
 */
@Component
public class OcrArtifactAssembler {

    private final DocumentRecognizer recognizer;

    public OcrArtifactAssembler() {
        this(new DefaultDocumentRecognizer());
    }

    public OcrArtifactAssembler(DocumentRecognizer recognizer) {
        this.recognizer = Objects.requireNonNull(recognizer, "recognizer");
    }

    public OcrArtifact fromRecognition(String attachmentId, String revision, RecognitionResult result) {
        Objects.requireNonNull(attachmentId, "attachmentId");
        Objects.requireNonNull(result, "result");
        List<RecognizedPage> sourcePages = result.getPages() == null ? List.of() : result.getPages();
        List<PageElement> elements = result.getElements() == null ? List.of() : result.getElements();
        List<OcrPage> pages = new ArrayList<>(sourcePages.size());
        for (RecognizedPage page : sourcePages) {
            pages.add(toPage(page, elements));
        }
        return recognizer.recognize(new DocumentRecognizeCommand(
                attachmentId,
                revision,
                result.getContentHash(),
                pages,
                result.getPageTotal(),
                result.getPageSuccess(),
                result.getOcrElapsedMs(),
                Boolean.TRUE.equals(result.getOcrCacheHit())));
    }

    private static OcrPage toPage(RecognizedPage page, List<PageElement> elements) {
        List<OcrBlock> blocks = mapBlocks(page);
        List<OcrTable> tables = mapTables(page, elements, blocks);
        return new OcrPage(
                page.getPageNo(),
                mapPageStatus(page.getStatus()),
                pageText(page),
                page.getOcrConfidence(),
                blocks,
                tables);
    }

    private static String pageText(RecognizedPage page) {
        if (StringUtils.hasText(page.getOcrText())) {
            return page.getOcrText();
        }
        if (StringUtils.hasText(page.getMergedText())) {
            return page.getMergedText();
        }
        return page.getNativeText() == null ? "" : page.getNativeText();
    }

    private static OcrStatus mapPageStatus(PageRecognizeStatus status) {
        if (status == null) {
            return OcrStatus.EMPTY;
        }
        return switch (status) {
            case SUCCESS -> OcrStatus.SUCCEEDED;
            case SKIPPED -> OcrStatus.EMPTY;
            case UNREADABLE, FAILED -> OcrStatus.FAILED;
        };
    }

    private static List<OcrBlock> mapBlocks(RecognizedPage page) {
        if (page.getBlocks() == null || page.getBlocks().isEmpty()) {
            return List.of();
        }
        List<OcrBlock> mapped = new ArrayList<>(page.getBlocks().size());
        for (OcrTextBlock block : page.getBlocks()) {
            mapped.add(new OcrBlock(
                    block.getBlockId(),
                    block.getPageNo() > 0 ? block.getPageNo() : page.getPageNo(),
                    block.getType(),
                    firstNonBlank(block.getNormalizedText(), block.getRawText()),
                    mapBox(block.getBbox()),
                    firstConfidence(block.getRecognitionConfidence(), block.getDetectionConfidence()),
                    block.getReadingOrder()));
        }
        return mapped;
    }

    private static List<OcrTable> mapTables(RecognizedPage page, List<PageElement> elements, List<OcrBlock> blocks) {
        List<OcrTable> tables = new ArrayList<>();
        for (PageElement element : elements) {
            if (element.getPageNo() != page.getPageNo()) {
                continue;
            }
            boolean table = element.getKind() == PageLayoutKind.TABLE || StringUtils.hasText(element.getTableMarkdown());
            if (!table) {
                continue;
            }
            String markdown = StringUtils.hasText(element.getTableMarkdown())
                    ? element.getTableMarkdown()
                    : nullToEmpty(element.getText());
            tables.add(new OcrTable(page.getPageNo(), markdown, element.getConfidence()));
        }
        if (tables.isEmpty() && page.getLayoutKind() == PageLayoutKind.TABLE && StringUtils.hasText(pageText(page))) {
            tables.add(new OcrTable(page.getPageNo(), pageText(page), page.getOcrConfidence()));
        }
        if (tables.isEmpty()) {
            blocks.stream()
                    .filter(OcrBlock::tableLike)
                    .findFirst()
                    .ifPresent(block -> tables.add(new OcrTable(page.getPageNo(), block.text(), block.confidence())));
        }
        return tables;
    }

    private static OcrBox mapBox(BoundingBox box) {
        if (box == null) {
            return OcrBox.empty();
        }
        return new OcrBox(box.getX(), box.getY(), box.getWidth(), box.getHeight(), box.getPageWidth(), box.getPageHeight());
    }

    private static Double firstConfidence(Double primary, Double fallback) {
        return primary != null ? primary : fallback;
    }

    private static String firstNonBlank(String primary, String fallback) {
        if (StringUtils.hasText(primary)) {
            return primary;
        }
        return fallback == null ? "" : fallback;
    }

    private static String nullToEmpty(String value) {
        return value == null ? "" : value;
    }
}
