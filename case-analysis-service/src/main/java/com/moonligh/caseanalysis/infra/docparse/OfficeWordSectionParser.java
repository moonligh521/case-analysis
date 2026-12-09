package com.moonligh.caseanalysis.infra.docparse;

import java.util.ArrayList;
import java.util.List;
import java.util.function.BiFunction;
import org.apache.poi.xwpf.usermodel.IBodyElement;
import org.apache.poi.xwpf.usermodel.XWPFDocument;
import org.apache.poi.xwpf.usermodel.XWPFParagraph;
import org.apache.poi.xwpf.usermodel.XWPFRun;
import org.apache.poi.xwpf.usermodel.XWPFTable;
import org.apache.poi.xwpf.usermodel.XWPFTableCell;
import org.apache.poi.xwpf.usermodel.XWPFTableRow;
import org.springframework.util.StringUtils;

/**
 * Word docx 按 body 顺序拆节：段落 / 表格 / 内嵌图；正文超长按语义边界切窗并重叠。
 */
public final class OfficeWordSectionParser {

    public record ParseOutcome(List<SectionDraft> sections, List<String> warnings) {}

    /**
     * @param ocrImage (bytes, mime) → OCR 文本；null 表示不做图 OCR
     */
    public static ParseOutcome parse(
            XWPFDocument doc, int sectionMaxChars, boolean imageOcrEnabled, BiFunction<byte[], String, String> ocrImage) {
        return parse(doc, sectionMaxChars, Math.max(80, sectionMaxChars / 8), imageOcrEnabled, ocrImage);
    }

    public static ParseOutcome parse(
            XWPFDocument doc,
            int sectionMaxChars,
            int overlapChars,
            boolean imageOcrEnabled,
            BiFunction<byte[], String, String> ocrImage) {
        List<SectionDraft> sections = new ArrayList<>();
        List<String> warnings = new ArrayList<>();
        if (doc == null) {
            return new ParseOutcome(sections, warnings);
        }
        int maxChars = Math.max(400, sectionMaxChars);
        int overlap = Math.max(0, Math.min(maxChars / 2, overlapChars));
        StringBuilder textBuf = new StringBuilder();
        int imgIdx = 0;
        int tableIdx = 0;
        int textPart = 1;

        for (IBodyElement el : doc.getBodyElements()) {
            if (el instanceof XWPFParagraph para) {
                List<byte[]> pics = extractPictures(para);
                String t = para.getText();
                if (StringUtils.hasText(t)) {
                    if (textBuf.length() > 0) {
                        textBuf.append('\n');
                    }
                    textBuf.append(t.trim());
                    if (textBuf.length() >= maxChars) {
                        textPart = flushTextWithOverlap(sections, textBuf, textPart, maxChars, overlap, false);
                    }
                }
                for (byte[] pic : pics) {
                    textPart = flushTextWithOverlap(sections, textBuf, textPart, maxChars, overlap, true);
                    imgIdx++;
                    sections.add(recognizeImage(imgIdx, pic, imageOcrEnabled, ocrImage, warnings));
                }
            } else if (el instanceof XWPFTable table) {
                textPart = flushTextWithOverlap(sections, textBuf, textPart, maxChars, overlap, true);
                tableIdx++;
                String md = tableToMarkdown(table);
                if (StringUtils.hasText(md)) {
                    sections.add(SectionDraft.ok("Word表格#" + tableIdx, PageLayoutKind.TABLE, PageRoute.TEXT, md));
                }
            }
        }
        flushTextWithOverlap(sections, textBuf, textPart, maxChars, overlap, true);

        if (sections.isEmpty()) {
            warnings.add("Word 未解析到可用段落/表格/图片文字。");
        }
        return new ParseOutcome(sections, warnings);
    }

    /**
     * @param finalFlush true=全部输出并清空；false=保留最后一窗在缓冲（窗间已含语义重叠）
     */
    static int flushTextWithOverlap(
            List<SectionDraft> sections,
            StringBuilder buf,
            int part,
            int maxChars,
            int overlap,
            boolean finalFlush) {
        if (buf == null || buf.length() == 0) {
            return part;
        }
        String t = buf.toString().trim();
        if (!StringUtils.hasText(t)) {
            buf.setLength(0);
            return part;
        }
        if (t.length() <= maxChars) {
            if (finalFlush) {
                sections.add(
                        SectionDraft.ok("Word正文#" + Math.max(1, part), PageLayoutKind.PLAIN_TEXT, PageRoute.TEXT, t));
                buf.setLength(0);
                return part + 1;
            }
            return part;
        }
        List<String> windows = SemanticOverlapSplitter.split(t, maxChars, overlap);
        int p = part;
        int emitUntil = finalFlush ? windows.size() : Math.max(0, windows.size() - 1);
        for (int i = 0; i < emitUntil; i++) {
            String w = windows.get(i);
            if (!StringUtils.hasText(w)) {
                continue;
            }
            sections.add(SectionDraft.ok("Word正文#" + Math.max(1, p), PageLayoutKind.PLAIN_TEXT, PageRoute.TEXT, w));
            p++;
        }
        buf.setLength(0);
        if (!finalFlush && !windows.isEmpty()) {
            buf.append(windows.get(windows.size() - 1));
        }
        return p;
    }

    private static SectionDraft recognizeImage(
            int idx,
            byte[] pic,
            boolean enabled,
            BiFunction<byte[], String, String> ocrImage,
            List<String> warnings) {
        String label = "Word图片#" + idx;
        if (!enabled || ocrImage == null) {
            warnings.add(label + "：未启用内嵌图 OCR，已跳过。");
            return SectionDraft.unreadable(label, PageRoute.IMAGE, "未启用内嵌图 OCR", pic);
        }
        try {
            String mime = guessMime(pic);
            String text = ocrImage.apply(pic, mime);
            if (OcrContentNormalizer.isUseful(text, 8)) {
                return SectionDraft.ok(label, PageLayoutKind.PHOTO_STAMP, PageRoute.IMAGE, text.trim());
            }
            return SectionDraft.unreadable(label, PageRoute.IMAGE, "内嵌图未能识别出有效文字", pic);
        } catch (Exception e) {
            warnings.add(label + "：OCR 失败 " + e.getMessage());
            return SectionDraft.unreadable(label, PageRoute.IMAGE, "内嵌图 OCR 失败", pic);
        }
    }

    private static List<byte[]> extractPictures(XWPFParagraph para) {
        List<byte[]> out = new ArrayList<>();
        if (para == null) {
            return out;
        }
        for (XWPFRun run : para.getRuns()) {
            if (run == null) {
                continue;
            }
            for (org.apache.poi.xwpf.usermodel.XWPFPicture pic : run.getEmbeddedPictures()) {
                if (pic == null || pic.getPictureData() == null) {
                    continue;
                }
                byte[] data = pic.getPictureData().getData();
                if (data != null && data.length > 0) {
                    out.add(data);
                }
            }
        }
        return out;
    }

    static String tableToMarkdown(XWPFTable table) {
        if (table == null || table.getRows() == null || table.getRows().isEmpty()) {
            return "";
        }
        StringBuilder sb = new StringBuilder();
        int colCount = 0;
        for (XWPFTableRow row : table.getRows()) {
            if (row != null && row.getTableCells() != null) {
                colCount = Math.max(colCount, row.getTableCells().size());
            }
        }
        if (colCount <= 0) {
            return "";
        }
        boolean headerDone = false;
        for (XWPFTableRow row : table.getRows()) {
            if (row == null) {
                continue;
            }
            List<XWPFTableCell> cells = row.getTableCells();
            sb.append('|');
            for (int c = 0; c < colCount; c++) {
                String v = "";
                if (cells != null && c < cells.size() && cells.get(c) != null) {
                    v = cells.get(c).getText();
                    if (v != null) {
                        v = v.replace('|', '/').replace('\n', ' ').trim();
                    }
                }
                sb.append(' ').append(v == null ? "" : v).append(" |");
            }
            sb.append('\n');
            if (!headerDone) {
                sb.append('|');
                for (int c = 0; c < colCount; c++) {
                    sb.append(" --- |");
                }
                sb.append('\n');
                headerDone = true;
            }
        }
        return sb.toString().trim();
    }

    private static String guessMime(byte[] data) {
        if (data == null || data.length < 3) {
            return "image/png";
        }
        if ((data[0] & 0xff) == 0xff && (data[1] & 0xff) == 0xd8) {
            return "image/jpeg";
        }
        if (data[0] == 'G' && data[1] == 'I' && data[2] == 'F') {
            return "image/gif";
        }
        return "image/png";
    }
}
