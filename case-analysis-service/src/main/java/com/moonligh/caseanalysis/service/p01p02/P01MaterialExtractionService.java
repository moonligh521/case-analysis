package com.moonligh.caseanalysis.service.p01p02;

import com.moonligh.caseanalysis.infra.docparse.PageRecognizeStatus;
import com.moonligh.caseanalysis.infra.docparse.RecognizedPage;
import java.util.List;
import java.util.Locale;
import java.util.Objects;

/**
 * Production P01 boundary: OCR page quality only. Semantic fields belong to P02.
 */
public final class P01MaterialExtractionService {
    private final MaterialPageQualityEvaluator qualityEvaluator;

    public P01MaterialExtractionService() {
        this(new MaterialPageQualityEvaluator());
    }

    P01MaterialExtractionService(MaterialPageQualityEvaluator qualityEvaluator) {
        this.qualityEvaluator = Objects.requireNonNull(qualityEvaluator, "qualityEvaluator");
    }

    public Result extract(
            String caseId, String materialId, String fileName, List<RecognizedPage> pages) {
        List<RecognizedPage> safePages = pages == null ? List.of() : List.copyOf(pages);
        return new Result(
                List.copyOf(qualityEvaluator.evaluate(materialId, safePages)),
                List.of(),
                List.of());
    }

    public Result extractConfirmed(
            String caseId, String materialId, String fileName, List<ConfirmedPage> pages) {
        List<RecognizedPage> recognized = pages.stream().map(page -> RecognizedPage.builder()
                .pageNo(page.pageNo())
                .status(PageRecognizeStatus.valueOf(page.status().toUpperCase(Locale.ROOT)))
                .nativeText(page.text())
                .mergedText(page.text())
                .ocrConfidence(null)
                .build()).toList();
        return extract(caseId, materialId, fileName, recognized);
    }

    public record ConfirmedPage(int pageNo, String text, String status) {
        public ConfirmedPage {
            if (pageNo < 1) throw new IllegalArgumentException("pageNo must be positive");
            Objects.requireNonNull(text, "text");
            Objects.requireNonNull(status, "status");
        }
    }

    public record Anchor(
            String anchorId, String materialId, String fileName, Integer pageNo, String quote) {}

    public record Result(
            List<MaterialPageQuality> pageQualities,
            List<MaterialFieldCandidate> candidates,
            List<Anchor> anchors) {}
}
