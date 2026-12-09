package com.moonligh.caseanalysis.infra.docparse;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import org.springframework.util.StringUtils;

/**
 * 分区 OCR 结果按阅读序合并。
 */
public final class RegionMerge {

    private RegionMerge() {}

    public static String merge(List<PageRegion> regions) {
        if (regions == null || regions.isEmpty()) {
            return "";
        }
        List<PageRegion> ordered = new ArrayList<>(regions);
        ordered.sort(Comparator.comparingDouble(PageRegion::getBboxY).thenComparingDouble(PageRegion::getBboxX));
        StringBuilder sb = new StringBuilder();
        for (PageRegion r : ordered) {
            if (r.getStatus() != PageRecognizeStatus.SUCCESS || !StringUtils.hasText(r.getText())) {
                continue;
            }
            String body = OcrContentNormalizer.normalize(r.getText());
            if (!StringUtils.hasText(body)) {
                continue;
            }
            if (sb.length() > 0) {
                sb.append("\n\n");
            }
            PageLayoutKind kind = r.getKind() == null ? PageLayoutKind.UNKNOWN : r.getKind();
            sb.append("【区").append(kind.name()).append("】\n").append(body.trim());
        }
        return sb.toString().trim();
    }

    public static int successUsefulCount(List<PageRegion> regions, int minChars) {
        if (regions == null) {
            return 0;
        }
        int n = 0;
        for (PageRegion r : regions) {
            if (r.getStatus() == PageRecognizeStatus.SUCCESS
                    && OcrContentNormalizer.isUseful(r.getText(), minChars)) {
                n++;
            }
        }
        return n;
    }
}
