package com.moonligh.caseanalysis.infra.docparse;

import java.util.Locale;
import java.util.regex.Pattern;
import org.springframework.util.StringUtils;

/**
 * OCR/合并文本正规化：去 HTML、压空白、剥常见扫描水印。
 * <p>通用规则，不含案由/当事人特判。
 */
public final class OcrContentNormalizer {

    private static final Pattern HTML_TAG =
            Pattern.compile("(?is)<script[^>]*>.*?</script>|<style[^>]*>.*?</style>|<[^>]+>");
    private static final Pattern WATERMARK_TOKEN =
            Pattern.compile(
                    "(?i)扫描(?:全能)?王|camscanner|\\bcreated\\b|请使用[^\\n]{0,20}扫描|scanned\\s*by[^\\n]*");
    private static final Pattern WATERMARK_LINE =
            Pattern.compile(
                    "(?i)^\\s*(扫描(?:全能)?王|camscanner|扫描件|created|请使用.*扫描)\\s*$");
    /** VL 偶发整页坐标 JSON，无阅读价值 */
    private static final Pattern OCR_JSON_BLOB =
            Pattern.compile("(?is)\\[\\s*\\{\\s*\"(?:rotate_rect|bbox|quad|points)\".*");
    private static final Pattern JSON_TEXT_FIELD =
            Pattern.compile("\"text\"\\s*:\\s*\"((?:\\\\.|[^\"\\\\])*)\"");
    /** TABLE 策略误用于正文时的模型套话 */
    private static final Pattern TABLE_META_LINE = Pattern.compile(
            "^【表】\\s*([（(]?无[）)]?|（[^】]{0,40}无表格[^】]{0,40}）|\\([^)]{0,40}无表格[^)]{0,40}\\)).*$");
    private static final Pattern TABLE_META_INLINE = Pattern.compile(
            "【表】\\s*[（(][^）)]{0,80}无表格[^）)]{0,80}[）)]");
    private static final Pattern CHAT_FALSE_PREFIX =
            Pattern.compile("(?m)^\\[时间不明]\\s*\\[未知]\\s*[:：]\\s*");

    private OcrContentNormalizer() {}

    public static String normalize(String raw) {
        if (!StringUtils.hasText(raw)) {
            return "";
        }
        String s = HTML_TAG.matcher(raw).replaceAll("\n");
        // 坐标 JSON：只保留 text 字段，避免整页噪声进 digest
        if (s.contains("rotate_rect") || s.contains("\"bbox\"") || s.contains("\"quad\"")) {
            StringBuilder texts = new StringBuilder();
            var m = JSON_TEXT_FIELD.matcher(s);
            while (m.find()) {
                String t = m.group(1);
                if (!StringUtils.hasText(t)) {
                    continue;
                }
                if (texts.length() > 0) {
                    texts.append(' ');
                }
                texts.append(t);
            }
            s = texts.toString();
        } else {
            s = OCR_JSON_BLOB.matcher(s).replaceAll("\n");
        }
        s = WATERMARK_TOKEN.matcher(s).replaceAll(" ");
        s = CHAT_FALSE_PREFIX.matcher(s).replaceAll("");
        s = TABLE_META_INLINE.matcher(s).replaceAll("");
        s = s.replace('\u00a0', ' ');
        StringBuilder sb = new StringBuilder();
        for (String line : s.split("\\R")) {
            String t = line.trim();
            if (t.isEmpty()) {
                continue;
            }
            if (WATERMARK_LINE.matcher(t).matches()) {
                continue;
            }
            if (TABLE_META_LINE.matcher(t).matches()) {
                continue;
            }
            if (t.matches("^【表】\\s*无\\s*$") || t.matches("^【表】\\s*（无）\\s*$")) {
                continue;
            }
            // 「【表】（说明）正文…」→ 丢掉说明头，保留正文
            if (t.startsWith("【表】") && (t.contains("无表格") || t.contains("合同条款") || t.contains("合同正文"))) {
                int cut = t.indexOf('）');
                if (cut < 0) {
                    cut = t.indexOf(')');
                }
                if (cut > 0 && cut + 1 < t.length()) {
                    t = t.substring(cut + 1).trim();
                    if (t.isEmpty()) {
                        continue;
                    }
                } else {
                    continue;
                }
            }
            if ("Created".equalsIgnoreCase(t)) {
                continue;
            }
            if (t.startsWith("{\"rotate_rect\"") || t.startsWith("[{\"rotate_rect\"")) {
                continue;
            }
            if (sb.length() > 0) {
                sb.append('\n');
            }
            sb.append(t);
        }
        return sb.toString().trim().replaceAll("[ \\t\\x0B\\f]+", " ");
    }

    public static int countEffective(String normalized) {
        return NativeTextQualityScorer.countEffectiveChars(normalized == null ? "" : normalized);
    }

    public static boolean isUseful(String rawOrNormalized, int minChars) {
        String n = normalize(rawOrNormalized);
        return countEffective(n) >= Math.max(1, minChars);
    }

    public static boolean isBlankLike(String raw, int minChars) {
        return !isUseful(raw, minChars);
    }

    static boolean looksLikeHtml(String raw) {
        if (!StringUtils.hasText(raw)) {
            return false;
        }
        String lower = raw.toLowerCase(Locale.ROOT);
        return lower.contains("<html") || lower.contains("<body") || lower.contains("<div");
    }
}
