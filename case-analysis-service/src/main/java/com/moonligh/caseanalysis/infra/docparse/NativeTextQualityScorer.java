package com.moonligh.caseanalysis.infra.docparse;

import java.util.regex.Pattern;

/**
 * 原生文字层质量评分，防止隐藏乱码文字层被当成可用 TEXT。
 */
public final class NativeTextQualityScorer {

    public enum Quality {
        EMPTY,
        THIN,
        GOOD,
        POOR
    }

    /** 扫描工具水印 / 页眉页脚噪声（不计有效正文） */
    private static final Pattern SCAN_NOISE = Pattern.compile(
            "(?i)扫描全能王|camscanner|\\bcreated\\b|请使用[^\\n]{0,24}扫描|scanned\\s*by[^\\n]*"
                    + "|第\\s*\\d+\\s*页\\s*[共/]\\s*\\d+\\s*页");

    private NativeTextQualityScorer() {}

    public static Quality score(String raw, int minGoodChars, int minThinChars) {
        String t = raw == null ? "" : raw.trim();
        if (t.isEmpty()) {
            return Quality.EMPTY;
        }
        String forScore = stripScanNoise(t);
        int effective = countEffectiveChars(forScore);
        if (effective < Math.max(1, minThinChars)) {
            // 整页几乎只有水印 → EMPTY，强制走 OCR
            if (countEffectiveChars(t) > 0 && effective == 0) {
                return Quality.EMPTY;
            }
            return effective == 0 ? Quality.EMPTY : Quality.THIN;
        }
        double printableRatio = printableRatio(forScore);
        double replacementRatio = replacementRatio(forScore);
        double avgLineLen = averageLineLength(forScore);
        if (replacementRatio > 0.08 || printableRatio < 0.55 || (effective > 40 && avgLineLen < 2.2)) {
            return Quality.POOR;
        }
        if (effective >= minGoodChars && printableRatio >= 0.7 && replacementRatio <= 0.03) {
            return Quality.GOOD;
        }
        if (effective >= minThinChars) {
            return Quality.THIN;
        }
        return Quality.EMPTY;
    }

    /** 去掉扫描水印后再计有效字。 */
    static String stripScanNoise(String t) {
        if (t == null || t.isEmpty()) {
            return "";
        }
        String s = SCAN_NOISE.matcher(t).replaceAll(" ");
        return s.replaceAll("[ \\t\\x0B\\f\\r]+", " ").replaceAll("\\n{3,}", "\n\n").trim();
    }

    static int countEffectiveChars(String t) {
        int n = 0;
        for (int i = 0; i < t.length(); ) {
            int cp = t.codePointAt(i);
            i += Character.charCount(cp);
            if (Character.isWhitespace(cp) || Character.isISOControl(cp)) {
                continue;
            }
            n++;
        }
        return n;
    }

    private static double printableRatio(String t) {
        if (t.isEmpty()) {
            return 0;
        }
        int ok = 0;
        int total = 0;
        for (int i = 0; i < t.length(); ) {
            int cp = t.codePointAt(i);
            i += Character.charCount(cp);
            if (Character.isWhitespace(cp)) {
                continue;
            }
            total++;
            if (!Character.isISOControl(cp) && cp != 0xFFFD) {
                ok++;
            }
        }
        return total == 0 ? 0 : (double) ok / total;
    }

    private static double replacementRatio(String t) {
        if (t.isEmpty()) {
            return 0;
        }
        int bad = 0;
        int total = 0;
        for (int i = 0; i < t.length(); ) {
            int cp = t.codePointAt(i);
            i += Character.charCount(cp);
            if (Character.isWhitespace(cp)) {
                continue;
            }
            total++;
            if (cp == 0xFFFD) {
                bad++;
            }
        }
        return total == 0 ? 0 : (double) bad / total;
    }

    private static double averageLineLength(String t) {
        String[] lines = t.split("\\R");
        int nonEmpty = 0;
        int sum = 0;
        for (String line : lines) {
            String s = line.trim();
            if (s.isEmpty()) {
                continue;
            }
            nonEmpty++;
            sum += s.length();
        }
        return nonEmpty == 0 ? 0 : (double) sum / nonEmpty;
    }
}
