package com.moonligh.caseanalysis.infra.docparse;

import java.util.Comparator;
import java.util.List;
import java.util.regex.Pattern;
import org.springframework.util.StringUtils;

/**
 * 识别结果对用户展示用正文选择：优先轻清洗全文，摘要仅作速览兜底。
 * <p>OCR 产品目标是「文件全部可见文字」；分区内部标签仅服务管线，展示前剥除。
 */
public final class RecognitionDisplayText {

    private static final Pattern ZONE_LABEL =
            Pattern.compile("(?m)^【区[A-Z_]+】\\s*");
    private static final Pattern BODY_LABEL = Pattern.compile("(?m)^【正文】\\s*");

    private RecognitionDisplayText() {}

    /**
     * 主返回正文：continuousText（已去水印/重复页眉）→ digest → textForLegacy。
     */
    public static String primary(RecognitionResult r) {
        if (r == null) {
            return "";
        }
        if (StringUtils.hasText(r.getContinuousText())) {
            return stripInternalLabels(r.getContinuousText());
        }
        if (StringUtils.hasText(r.getDigest())) {
            return stripInternalLabels(r.getDigest());
        }
        return StringUtils.hasText(r.getTextForLegacy())
                ? stripInternalLabels(r.getTextForLegacy())
                : "";
    }

    /**
     * 面向用户编辑框的完整附件正文。
     *
     * <p>与 {@link #primary(RecognitionResult)} 不同，此方法不使用连续正文或摘要作为主来源：
     * 它按原始页码逐页输出，并保留附件和页码边界，避免合同、验收单等材料在后续分析前被
     * 摘要、跨页拼接或整理稿改写。单页没有可用文字时也保留占位，便于用户回看原件补录。</p>
     */
    public static String fullDocument(String fileName, RecognitionResult r) {
        String safeFileName = StringUtils.hasText(fileName)
                ? fileName.trim()
                : (r != null && StringUtils.hasText(r.getFileName()) ? r.getFileName().trim() : "附件");
        if (r == null || r.getPages() == null || r.getPages().isEmpty()) {
            String fallback = primary(r);
            return StringUtils.hasText(fallback)
                    ? "【附件：" + safeFileName + "】\n" + fallback
                    : "";
        }

        int total = r.getPageTotal() > 0 ? r.getPageTotal() : r.getPages().size();
        StringBuilder out = new StringBuilder();
        List<RecognizedPage> pages = r.getPages().stream()
                .filter(page -> page != null)
                .sorted(Comparator.comparingInt(RecognizedPage::getPageNo))
                .toList();
        for (RecognizedPage page : pages) {
            if (out.length() > 0) {
                out.append("\n\n");
            }
            out.append("【附件：").append(safeFileName).append("｜第 ")
                    .append(page.getPageNo()).append('/').append(total).append(" 页】\n");
            String text = firstText(page.getMergedText(), page.getOcrText(), page.getNativeText());
            if (StringUtils.hasText(text)) {
                out.append(stripInternalLabels(text));
            } else {
                out.append("【本页未识别出可用文字，请对照原件核对】");
            }
        }
        return out.toString().trim();
    }

    private static String firstText(String... candidates) {
        for (String candidate : candidates) {
            if (StringUtils.hasText(candidate)) {
                return candidate;
            }
        }
        return "";
    }

    /** 优先级摘要速览；无则空串。 */
    public static String digestPreview(RecognitionResult r) {
        if (r == null || !StringUtils.hasText(r.getDigest())) {
            return "";
        }
        return stripInternalLabels(r.getDigest());
    }

    /** 剥除分区 OCR 内部标签，保留正文内容。 */
    public static String stripInternalLabels(String text) {
        if (!StringUtils.hasText(text)) {
            return text == null ? "" : text;
        }
        String out = ZONE_LABEL.matcher(text).replaceAll("");
        out = BODY_LABEL.matcher(out).replaceAll("");
        return out.trim();
    }
}
