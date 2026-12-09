package com.moonligh.caseanalysis.material;

import com.moonligh.caseanalysis.common.ocr.OcrArtifact;
import com.moonligh.caseanalysis.common.ocr.OcrBlock;
import com.moonligh.caseanalysis.common.ocr.OcrPage;
import java.util.ArrayList;
import java.util.List;

/**
 * Material SPI 的下游只读工件。确认稿只在其所基于的 artifactRevision 仍为当前版本时有效。
 * analysis 只能读取安全投影（确认稿、页视图和页质量），不得依赖 {@link #ocr()} 引擎结构。
 */
public record MaterialArtifact(
        String attachmentId,
        String artifactRevision,
        OcrArtifact ocr,
        boolean confirmed,
        String confirmationRevision,
        String confirmedText,
        String fileName) {

    public MaterialArtifact(
            String attachmentId,
            String artifactRevision,
            OcrArtifact ocr,
            boolean confirmed,
            String confirmationRevision,
            String confirmedText) {
        this(attachmentId, artifactRevision, ocr, confirmed, confirmationRevision, confirmedText, "");
    }

    public MaterialArtifact(
            String attachmentId,
            String artifactRevision,
            OcrArtifact ocr,
            boolean confirmed,
            String confirmationRevision) {
        this(attachmentId, artifactRevision, ocr, confirmed, confirmationRevision, null, "");
    }

    public List<MaterialPageView> pages() {
        if (ocr == null || ocr.pages() == null) {
            return List.of();
        }
        List<MaterialPageView> out = new ArrayList<>();
        for (OcrPage page : ocr.pages()) {
            if (page == null || page.pageNo() <= 0) {
                continue;
            }
            List<MaterialBlockView> blocks = new ArrayList<>();
            if (page.blocks() != null) {
                for (OcrBlock block : page.blocks()) {
                    if (block == null) {
                        continue;
                    }
                    blocks.add(new MaterialBlockView(block.blockId(), block.text()));
                }
            }
            out.add(new MaterialPageView(page.pageNo(), page.text(), blocks));
        }
        return List.copyOf(out);
    }

    public List<MaterialPageQualityView> pageQualities() {
        if (ocr == null || ocr.pages() == null) {
            return List.of();
        }
        List<MaterialPageQualityView> out = new ArrayList<>();
        for (OcrPage page : ocr.pages()) {
            if (page == null) {
                continue;
            }
            out.add(new MaterialPageQualityView(
                    page.pageNo(),
                    page.status() == null ? null : page.status().name(),
                    page.text(),
                    page.confidence(),
                    page.tables() != null && !page.tables().isEmpty()));
        }
        return List.copyOf(out);
    }
}
