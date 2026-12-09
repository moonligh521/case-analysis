package com.moonligh.caseanalysis.domain.caseanalysis.model;

import com.moonligh.caseanalysis.material.MaterialPageQualityView;
import com.moonligh.caseanalysis.material.MaterialSelection;
import java.util.List;

/** 已选择材料的独立分析投影；不暴露 MaterialArtifact 内部 OCR 工件。 */
public record MaterialArtifactEntry(
        String attachmentId,
        String artifactRevision,
        String confirmationRevision,
        boolean confirmed,
        String relevance,
        boolean excluded,
        String confirmedText,
        List<PageQuality> pageQualities,
        String fileName) {

    public MaterialArtifactEntry {
        relevance = relevance == null ? "RELATED" : relevance;
        confirmedText = confirmedText == null ? "" : confirmedText;
        pageQualities = pageQualities == null ? List.of() : List.copyOf(pageQualities);
        fileName = fileName == null ? "" : fileName;
    }

    public MaterialArtifactEntry(
            String attachmentId,
            String artifactRevision,
            String confirmationRevision,
            boolean confirmed,
            String relevance,
            boolean excluded,
            String confirmedText,
            List<PageQuality> pageQualities) {
        this(attachmentId, artifactRevision, confirmationRevision, confirmed,
                relevance, excluded, confirmedText, pageQualities, "");
    }

    public static MaterialArtifactEntry included(
            String attachmentId,
            String artifactRevision,
            String confirmationRevision,
            boolean confirmed,
            String confirmedText,
            List<MaterialPageQualityView> qualities) {
        List<PageQuality> summaries = qualities == null
                ? List.of()
                : qualities.stream().filter(java.util.Objects::nonNull).map(PageQuality::from).toList();
        return new MaterialArtifactEntry(
                attachmentId, artifactRevision, confirmationRevision, confirmed,
                "RELATED", false, confirmedText, summaries, "");
    }

    public static MaterialArtifactEntry fromSelection(
            String attachmentId,
            String artifactRevision,
            String confirmationRevision,
            boolean confirmed,
            String confirmedText,
            List<MaterialPageQualityView> qualities,
            String fileName,
            MaterialSelection selection) {
        List<PageQuality> summaries = qualities == null
                ? List.of()
                : qualities.stream().filter(java.util.Objects::nonNull).map(PageQuality::from).toList();
        MaterialSelection effective = java.util.Objects.requireNonNull(selection, "selection");
        return new MaterialArtifactEntry(
                attachmentId, artifactRevision, confirmationRevision,
                confirmed && !effective.excluded(), effective.relevance(), effective.excluded(),
                effective.excluded() ? "" : confirmedText, summaries, fileName);
    }

    public boolean hasReadableLocatedConfirmedText() {
        return confirmed && !confirmedText.isBlank()
                && pageQualities.stream().anyMatch(PageQuality::readable);
    }

    public record PageQuality(
            int pageNo,
            String status,
            Double confidence,
            boolean tablePage) {
        static PageQuality from(MaterialPageQualityView quality) {
            return new PageQuality(
                    quality.pageNo(), quality.status(), quality.confidence(), quality.tablePage());
        }

        boolean readable() {
            return pageNo > 0
                    && !"FAILED".equalsIgnoreCase(status)
                    && !"UNREADABLE".equalsIgnoreCase(status);
        }
    }
}
