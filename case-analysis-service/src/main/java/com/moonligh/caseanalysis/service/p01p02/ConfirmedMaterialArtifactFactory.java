package com.moonligh.caseanalysis.service.p01p02;

import com.moonligh.caseanalysis.common.ocr.OcrArtifact;
import com.moonligh.caseanalysis.common.ocr.OcrPage;
import com.moonligh.caseanalysis.common.ocr.OcrStatus;
import com.moonligh.caseanalysis.material.MaterialArtifact;
import java.util.List;
import java.util.Objects;

/** Material-owned fixture boundary for a frozen confirmed OCR artifact. */
public final class ConfirmedMaterialArtifactFactory {

    public MaterialArtifact create(
            String materialId, String fileName, List<ConfirmedPage> confirmedPages) {
        List<OcrPage> pages = confirmedPages.stream()
                .map(page -> new OcrPage(
                        page.pageNo(),
                        "SUCCESS".equals(page.status()) ? OcrStatus.SUCCEEDED : OcrStatus.FAILED,
                        page.text(),
                        "SUCCESS".equals(page.status()) ? 1.0 : 0.0,
                        List.of(),
                        List.of()))
                .toList();
        OcrArtifact ocr = new OcrArtifact(
                materialId,
                "1",
                confirmedPages.toString(),
                pages.stream().allMatch(page -> page.status() == OcrStatus.SUCCEEDED)
                        ? OcrStatus.SUCCEEDED : OcrStatus.PARTIAL,
                pages,
                null);
        String confirmedText = confirmedPages.stream()
                .filter(page -> "SUCCESS".equals(page.status()))
                .map(ConfirmedPage::text)
                .collect(java.util.stream.Collectors.joining("\n"));
        return new MaterialArtifact(materialId, "1", ocr, true, "1", confirmedText, fileName);
    }

    public record ConfirmedPage(int pageNo, String text, String status) {
        public ConfirmedPage {
            if (pageNo < 1) throw new IllegalArgumentException("pageNo must be positive");
            Objects.requireNonNull(text, "text");
            Objects.requireNonNull(status, "status");
        }
    }
}
