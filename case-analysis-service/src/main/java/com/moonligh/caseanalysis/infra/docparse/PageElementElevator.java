package com.moonligh.caseanalysis.infra.docparse;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.springframework.util.StringUtils;

/**
 * 从 pages/regions 提升 {@link PageElement}（E4-A）。
 */
public final class PageElementElevator {

    private PageElementElevator() {}

    public static List<PageElement> elevate(RecognitionResult recognition) {
        if (recognition == null) {
            return List.of();
        }
        return elevate(recognition.getPages(), recognition.getPagePreviewUrls());
    }

    public static List<PageElement> elevate(List<RecognizedPage> pages, Map<Integer, String> pagePreviewUrls) {
        if (pages == null || pages.isEmpty()) {
            return List.of();
        }
        List<PageElement> out = new ArrayList<>();
        int seq = 1;
        for (RecognizedPage p : pages) {
            if (p == null || p.getStatus() != PageRecognizeStatus.SUCCESS) {
                continue;
            }
            String asset = resolveAsset(p, pagePreviewUrls);
            if (p.getRegions() != null && !p.getRegions().isEmpty()) {
                for (PageRegion r : p.getRegions()) {
                    PageElement el = fromRegion(p.getPageNo(), r, asset, seq);
                    if (el != null) {
                        out.add(el);
                        seq++;
                    }
                }
                continue;
            }
            PageElement pageLevel = fromPageWithoutRegions(p, asset, seq);
            if (pageLevel != null) {
                out.add(pageLevel);
                seq++;
            }
        }
        return List.copyOf(out);
    }

    private static PageElement fromRegion(int pageNo, PageRegion r, String pageAsset, int seq) {
        if (r == null) {
            return null;
        }
        String text = r.getText() == null ? "" : r.getText().trim();
        PageLayoutKind kind = r.getKind() == null ? PageLayoutKind.UNKNOWN : r.getKind();
        if (!StringUtils.hasText(text) && kind != PageLayoutKind.PHOTO_STAMP) {
            return null;
        }
        String tableMd = null;
        if (kind == PageLayoutKind.TABLE && looksLikeMarkdownTable(text)) {
            tableMd = text;
        }
        String asset = kind == PageLayoutKind.PHOTO_STAMP ? pageAsset : null;
        String id = StringUtils.hasText(r.getRegionId()) ? r.getRegionId() : ("e" + seq);
        return PageElement.builder()
                .elementId(id)
                .pageNo(pageNo)
                .kind(kind)
                .bboxX(r.getBboxX())
                .bboxY(r.getBboxY())
                .bboxW(r.getBboxW())
                .bboxH(r.getBboxH())
                .confidence(r.getConfidence())
                .text(text)
                .tableMarkdown(tableMd)
                .assetUrl(asset)
                .status(r.getStatus() == null ? PageRecognizeStatus.SUCCESS : r.getStatus())
                .build();
    }

    private static PageElement fromPageWithoutRegions(RecognizedPage p, String asset, int seq) {
        PageLayoutKind kind = p.getLayoutKind();
        if (kind == null
                || kind == PageLayoutKind.PLAIN_TEXT
                || kind == PageLayoutKind.UNKNOWN
                || kind == PageLayoutKind.MIXED) {
            return null;
        }
        String text = p.getMergedText() == null ? "" : p.getMergedText().trim();
        if (!StringUtils.hasText(text) && kind != PageLayoutKind.PHOTO_STAMP) {
            return null;
        }
        String tableMd = null;
        if (kind == PageLayoutKind.TABLE) {
            tableMd = looksLikeMarkdownTable(text) ? text : text;
        }
        return PageElement.builder()
                .elementId("e" + seq)
                .pageNo(p.getPageNo())
                .kind(kind)
                .confidence(p.getLayoutConfidence())
                .text(text)
                .tableMarkdown(tableMd)
                .assetUrl(kind == PageLayoutKind.PHOTO_STAMP ? asset : null)
                .status(PageRecognizeStatus.SUCCESS)
                .build();
    }

    private static String resolveAsset(RecognizedPage p, Map<Integer, String> urls) {
        if (StringUtils.hasText(p.getPreviewUrl())) {
            return p.getPreviewUrl();
        }
        if (urls != null && urls.containsKey(p.getPageNo())) {
            return urls.get(p.getPageNo());
        }
        return null;
    }

    static boolean looksLikeMarkdownTable(String text) {
        if (!StringUtils.hasText(text)) {
            return false;
        }
        if (text.contains("|") && text.contains("---")) {
            return true;
        }
        long pipeLines = text.lines().filter(l -> l != null && l.contains("|")).count();
        return pipeLines >= 2;
    }
}
