package com.moonligh.caseanalysis.infra.docparse;

import com.moonligh.caseanalysis.infra.ocr.OcrProperties;
import java.util.ArrayList;
import java.util.List;
import org.springframework.util.StringUtils;

/**
 * PDF 文字页超长时按语义切窗并重叠（与 Word/TXT 同策略）；表/图页不切。
 */
public final class PdfPlainTextWindowExpander {

    private PdfPlainTextWindowExpander() {}

    public static List<RecognizedPage> expand(List<RecognizedPage> pages, OcrProperties props) {
        if (pages == null || pages.isEmpty()) {
            return pages == null ? List.of() : pages;
        }
        int maxChars = props == null ? 3000 : Math.max(500, props.getPdfTextSectionChars());
        int overlap = props == null ? 360 : Math.max(80, props.getPdfTextSectionOverlapChars());
        List<RecognizedPage> out = new ArrayList<>();
        for (RecognizedPage p : pages) {
            if (p == null) {
                continue;
            }
            if (!shouldExpand(p, maxChars)) {
                out.add(p);
                continue;
            }
            String full = StringUtils.hasText(p.getMergedText()) ? p.getMergedText() : p.getNativeText();
            List<String> windows = SemanticOverlapSplitter.split(full, maxChars, overlap);
            if (windows.size() <= 1) {
                out.add(p);
                continue;
            }
            int m = windows.size();
            for (int i = 0; i < m; i++) {
                String w = windows.get(i);
                String labeled = "【第" + p.getPageNo() + "页·段" + (i + 1) + "/" + m + "】\n" + w;
                out.add(p.toBuilder()
                        .mergedText(labeled)
                        .nativeText(i == 0 ? (p.getNativeText() == null ? full : p.getNativeText()) : "")
                        .ocrText(i == 0 ? (p.getOcrText() == null ? "" : p.getOcrText()) : "")
                        .layoutKind(p.getLayoutKind() == null || p.getLayoutKind() == PageLayoutKind.UNKNOWN
                                ? PageLayoutKind.PLAIN_TEXT
                                : p.getLayoutKind())
                        .previewPng(i == 0 ? p.getPreviewPng() : null)
                        .build());
            }
        }
        return out;
    }

    static boolean shouldExpand(RecognizedPage p, int maxChars) {
        if (p.getStatus() != PageRecognizeStatus.SUCCESS) {
            return false;
        }
        PageLayoutKind kind = p.getLayoutKind();
        if (kind == PageLayoutKind.TABLE
                || kind == PageLayoutKind.PHOTO_STAMP
                || kind == PageLayoutKind.FORM_RECEIPT
                || kind == PageLayoutKind.CHAT_SCREENSHOT) {
            return false;
        }
        // 扫描图页若已是整页 OCR 且标成 IMAGE，仍可能是大段文字 → 允许按文字切
        if (p.getRoute() == PageRoute.IMAGE && kind != null && kind != PageLayoutKind.PLAIN_TEXT
                && kind != PageLayoutKind.UNKNOWN
                && kind != PageLayoutKind.MIXED) {
            return false;
        }
        String text = StringUtils.hasText(p.getMergedText()) ? p.getMergedText() : p.getNativeText();
        return StringUtils.hasText(text) && text.length() > maxChars;
    }
}
