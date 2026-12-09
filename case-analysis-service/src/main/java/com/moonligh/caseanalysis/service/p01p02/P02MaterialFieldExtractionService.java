package com.moonligh.caseanalysis.service.p01p02;

import com.moonligh.caseanalysis.infra.docparse.PageRecognizeStatus;
import com.moonligh.caseanalysis.infra.docparse.RecognizedPage;
import java.util.List;
import java.util.Locale;

/** P02 semantic extraction from OCR text; never exposed as a P01 confirmation API. */
public final class P02MaterialFieldExtractionService {
    private final MaterialFieldCandidateExtractor extractor = new MaterialFieldCandidateExtractor();

    public List<MaterialFieldCandidate> extractConfirmed(
            String caseId,
            String materialId,
            String fileName,
            List<P01MaterialExtractionService.ConfirmedPage> pages) {
        List<RecognizedPage> recognized = pages.stream()
                .map(page -> RecognizedPage.builder()
                        .pageNo(page.pageNo())
                        .status(PageRecognizeStatus.valueOf(page.status().toUpperCase(Locale.ROOT)))
                        .nativeText(page.text())
                        .mergedText(page.text())
                        .ocrConfidence(null)
                        .build())
                .toList();
        return List.copyOf(extractor.extract(caseId, materialId, fileName, recognized));
    }
}
