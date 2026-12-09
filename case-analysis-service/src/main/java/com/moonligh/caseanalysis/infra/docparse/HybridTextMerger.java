package com.moonligh.caseanalysis.infra.docparse;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.springframework.util.StringUtils;

/**
 * HYBRID 页：native 为骨架，从 OCR 补 native 未覆盖的关键片段。
 */
public final class HybridTextMerger {

    private static final Pattern ENTITY = Pattern.compile(
            "(\\d{1,3}(?:,\\d{3})*(?:\\.\\d+)?\\s*元)"
                    + "|(\\d{4}[-年/.]\\d{1,2}[-月/.]\\d{1,2}日?)"
                    + "|((?:SF|YT|ZT|JD|顺丰|运单|单号)[:：\\s]?[A-Za-z0-9-]{6,})"
                    + "|([1-9]\\d{10,18})");

    private HybridTextMerger() {}

    public static MergeOutcome merge(String nativeText, String ocrText) {
        String nativeTrim = nativeText == null ? "" : nativeText.trim();
        String ocrTrim = ocrText == null ? "" : ocrText.trim();
        String nativeNorm = OcrContentNormalizer.normalize(nativeTrim);
        String ocrNorm = OcrContentNormalizer.normalize(ocrTrim);
        // native 仅水印/空壳且 OCR 有正文：整页以 OCR 为准（通用）
        if (!OcrContentNormalizer.isUseful(nativeNorm, 8) && OcrContentNormalizer.isUseful(ocrNorm, 8)) {
            return new MergeOutcome(ocrNorm, List.of());
        }
        if (!StringUtils.hasText(ocrNorm)) {
            return new MergeOutcome(nativeNorm, List.of());
        }
        if (!StringUtils.hasText(nativeNorm)) {
            return new MergeOutcome(ocrNorm, List.of());
        }
        if (similarity(nativeNorm, ocrNorm) >= 0.82) {
            return new MergeOutcome(nativeNorm, List.of());
        }
        List<String> supplements = new ArrayList<>();
        List<String> conflicts = new ArrayList<>();
        Set<String> seen = new LinkedHashSet<>();
        Matcher m = ENTITY.matcher(ocrNorm);
        while (m.find()) {
            String hit = m.group().trim();
            if (hit.isEmpty() || seen.contains(hit)) {
                continue;
            }
            seen.add(hit);
            if (nativeNorm.contains(hit)) {
                continue;
            }
            if (hit.endsWith("元") && nativeNorm.contains("元") && !nativeNorm.contains(hit)) {
                conflicts.add("金额可能不一致：原文含金额，OCR 另见「" + hit + "」");
            }
            supplements.add(hit);
        }
        if (supplements.isEmpty() && ocrNorm.length() > nativeNorm.length() * 1.2
                && !nativeNorm.contains(ocrNorm.substring(0, Math.min(20, ocrNorm.length())))) {
            String extra = ocrNorm.length() > 400 ? ocrNorm.substring(0, 400) + "…" : ocrNorm;
            supplements.add(extra);
        }
        if (supplements.isEmpty()) {
            return new MergeOutcome(nativeNorm, conflicts);
        }
        String merged = nativeNorm + "\n【OCR补】" + String.join("；", supplements);
        return new MergeOutcome(merged, conflicts);
    }

    static double similarity(String a, String b) {
        if (a.equals(b)) {
            return 1.0;
        }
        int max = Math.max(a.length(), b.length());
        if (max == 0) {
            return 1.0;
        }
        int same = 0;
        int n = Math.min(a.length(), b.length());
        for (int i = 0; i < n; i++) {
            if (a.charAt(i) == b.charAt(i)) {
                same++;
            }
        }
        // 粗略：再看包含关系
        if (a.contains(b) || b.contains(a)) {
            return Math.max((double) same / max, 0.85);
        }
        return (double) same / max;
    }

    public record MergeOutcome(String mergedText, List<String> conflicts) {}
}
