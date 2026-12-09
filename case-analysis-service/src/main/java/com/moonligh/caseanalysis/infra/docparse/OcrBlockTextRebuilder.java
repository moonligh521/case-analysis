package com.moonligh.caseanalysis.infra.docparse;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import org.springframework.util.StringUtils;

/**
 * 用 OCR 坐标块重建可读正文（表格优先），避免只依赖 VL Markdown。
 */
public final class OcrBlockTextRebuilder {

    private OcrBlockTextRebuilder() {}

    /**
     * 按阅读序/坐标分行：同行（y 接近）用 Tab 分隔，行间换行。
     */
    public static String toPlainText(List<OcrTextBlock> blocks) {
        if (blocks == null || blocks.isEmpty()) {
            return "";
        }
        List<OcrTextBlock> usable = new ArrayList<>();
        for (OcrTextBlock b : blocks) {
            if (b == null || !StringUtils.hasText(b.getRawText())) {
                continue;
            }
            usable.add(b);
        }
        if (usable.isEmpty()) {
            return "";
        }
        usable.sort(Comparator
                .comparingDouble(OcrBlockTextRebuilder::sortY)
                .thenComparingDouble(OcrBlockTextRebuilder::sortX)
                .thenComparingInt(b -> b.getReadingOrder() == null ? Integer.MAX_VALUE : b.getReadingOrder()));

        double rowTol = rowTolerance(usable);
        StringBuilder out = new StringBuilder();
        StringBuilder line = new StringBuilder();
        Double lineY = null;
        for (OcrTextBlock b : usable) {
            double y = sortY(b);
            if (lineY == null) {
                lineY = y;
                line.append(b.getRawText().trim());
                continue;
            }
            if (Math.abs(y - lineY) <= rowTol) {
                if (line.length() > 0) {
                    line.append('\t');
                }
                line.append(b.getRawText().trim());
            } else {
                flushLine(out, line);
                lineY = y;
                line.append(b.getRawText().trim());
            }
        }
        flushLine(out, line);
        return out.toString().trim();
    }

    /**
     * 块文本足够用时优先于 Markdown；否则返回 markdown（可空）。
     */
    public static String preferBlocksOrMarkdown(List<OcrTextBlock> blocks, String markdown, int minChars) {
        String fromBlocks = toPlainText(blocks);
        int need = Math.max(1, minChars);
        if (OcrContentNormalizer.countEffective(fromBlocks) >= need) {
            return fromBlocks;
        }
        return markdown == null ? "" : markdown;
    }

    private static void flushLine(StringBuilder out, StringBuilder line) {
        if (line.length() == 0) {
            return;
        }
        if (out.length() > 0) {
            out.append('\n');
        }
        out.append(line);
        line.setLength(0);
    }

    private static double sortY(OcrTextBlock b) {
        if (b.getBbox() != null) {
            return b.getBbox().getY();
        }
        return b.getReadingOrder() == null ? 0 : b.getReadingOrder();
    }

    private static double sortX(OcrTextBlock b) {
        if (b.getBbox() != null) {
            return b.getBbox().getX();
        }
        return 0;
    }

    private static double rowTolerance(List<OcrTextBlock> blocks) {
        double sumH = 0;
        int n = 0;
        for (OcrTextBlock b : blocks) {
            if (b.getBbox() != null && b.getBbox().getHeight() > 0) {
                sumH += b.getBbox().getHeight();
                n++;
            }
        }
        if (n == 0) {
            return 12;
        }
        return Math.max(8, (sumH / n) * 0.6);
    }
}
