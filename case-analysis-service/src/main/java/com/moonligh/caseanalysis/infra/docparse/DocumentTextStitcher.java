package com.moonligh.caseanalysis.infra.docparse;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;
import org.springframework.util.StringUtils;

/**
 * 跨页/跨节连续正文缝合（E2）：剥重复短页眉 + 未完句续接。
 */
public final class DocumentTextStitcher {

    private static final Pattern SENTENCE_END = Pattern.compile(".*[。！？!?；;：:\\.…]\\s*$");

    public record StitchOutcome(String continuousText, int joins, int headersStripped) {}

    private DocumentTextStitcher() {}

    public static StitchOutcome stitch(List<RecognizedPage> pages) {
        if (pages == null || pages.isEmpty()) {
            return new StitchOutcome("", 0, 0);
        }
        List<String> bodies = new ArrayList<>();
        for (RecognizedPage p : pages) {
            if (p == null || p.getStatus() != PageRecognizeStatus.SUCCESS) {
                continue;
            }
            String t = OcrContentNormalizer.normalize(p.getMergedText());
            if (StringUtils.hasText(t)) {
                bodies.add(t);
            }
        }
        if (bodies.isEmpty()) {
            return new StitchOutcome("", 0, 0);
        }
        int stripped = stripRepeatedHeaders(bodies);
        StringBuilder sb = new StringBuilder();
        int joins = 0;
        for (int i = 0; i < bodies.size(); i++) {
            String cur = bodies.get(i);
            if (!StringUtils.hasText(cur)) {
                continue;
            }
            if (sb.length() == 0) {
                sb.append(stripPdfSegmentLabel(cur));
                continue;
            }
            String prev = sb.toString();
            if (shouldJoin(prev, cur)) {
                sb.setLength(0);
                sb.append(appendWithOverlapDrop(prev, cur));
                joins++;
            } else if (cur.matches("(?s)^【第\\d+页.\\s*段\\d+/\\d+】\\n.*")) {
                // 同页续段：句已结束也去重叠后追加
                sb.setLength(0);
                sb.append(appendWithOverlapDrop(prev, cur));
            } else {
                sb.append("\n\n").append(stripPdfSegmentLabel(cur));
            }
        }
        return new StitchOutcome(sb.toString().trim(), joins, stripped);
    }

    static boolean shouldJoin(String prev, String next) {
        if (!StringUtils.hasText(prev) || !StringUtils.hasText(next)) {
            return false;
        }
        if (next.startsWith("【") || next.startsWith("|") || next.startsWith("#")) {
            // 同页分段标签仍允许与上文语义衔接判断
            if (!next.matches("(?s)^【第\\d+页.\\s*段\\d+/\\d+】\\n.*")) {
                return false;
            }
        }
        String lastLine = lastNonEmptyLine(prev);
        String firstLine = firstNonEmptyLine(stripPdfSegmentLabel(next));
        if (!StringUtils.hasText(lastLine) || !StringUtils.hasText(firstLine)) {
            return false;
        }
        if (SENTENCE_END.matcher(lastLine).matches()) {
            return false;
        }
        if (firstLine.length() <= 20 && (firstLine.startsWith("第") || firstLine.endsWith("条"))) {
            return false;
        }
        return true;
    }

    /** 去掉 PDF 段标签后再拼，并去掉与上文重叠的前缀（语义 overlap 窗）。 */
    static String appendWithOverlapDrop(String prev, String next) {
        String body = stripPdfSegmentLabel(next);
        String dropped = dropOverlapPrefix(prev, body, 400);
        return prev + dropped;
    }

    static String stripPdfSegmentLabel(String text) {
        if (!StringUtils.hasText(text)) {
            return "";
        }
        return text.replaceFirst("^【第\\d+页.\\s*段\\d+/\\d+】\\s*", "");
    }

    static String dropOverlapPrefix(String prev, String next, int maxOverlap) {
        if (!StringUtils.hasText(prev) || !StringUtils.hasText(next)) {
            return next == null ? "" : next;
        }
        int max = Math.min(maxOverlap, Math.min(prev.length(), next.length()));
        for (int len = max; len >= 12; len--) {
            String suffix = prev.substring(prev.length() - len);
            if (next.startsWith(suffix)) {
                return next.substring(len);
            }
        }
        // 句级：next 首句已在 prev 末尾出现
        int cut = indexOfSentenceEnd(next);
        if (cut >= 12 && cut <= max) {
            String firstSent = next.substring(0, cut);
            if (prev.endsWith(firstSent) || prev.contains(firstSent)) {
                return next.substring(cut);
            }
        }
        return next;
    }

    private static int indexOfSentenceEnd(String text) {
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            if (c == '。' || c == '！' || c == '？' || c == ';' || c == '；') {
                return i + 1;
            }
        }
        return -1;
    }

    /** 连续 ≥3 页重复的短行视为页眉页脚，从各页首行剥离。 */
    static int stripRepeatedHeaders(List<String> bodies) {
        if (bodies.size() < 3) {
            return 0;
        }
        Map<String, Integer> firstLineCount = new HashMap<>();
        List<String> firsts = new ArrayList<>();
        for (String b : bodies) {
            String fl = firstNonEmptyLine(b);
            firsts.add(fl);
            if (StringUtils.hasText(fl) && fl.length() <= 40) {
                firstLineCount.merge(fl, 1, Integer::sum);
            }
        }
        int stripped = 0;
        for (Map.Entry<String, Integer> e : firstLineCount.entrySet()) {
            if (e.getValue() < 3) {
                continue;
            }
            String header = e.getKey();
            for (int i = 0; i < bodies.size(); i++) {
                if (header.equals(firsts.get(i))) {
                    bodies.set(i, removeFirstLine(bodies.get(i)));
                    stripped++;
                }
            }
        }
        return stripped;
    }

    private static String firstNonEmptyLine(String t) {
        if (t == null) {
            return "";
        }
        for (String line : t.split("\\R")) {
            if (StringUtils.hasText(line)) {
                return line.trim();
            }
        }
        return "";
    }

    private static String lastNonEmptyLine(String t) {
        if (t == null) {
            return "";
        }
        String[] lines = t.split("\\R");
        for (int i = lines.length - 1; i >= 0; i--) {
            if (StringUtils.hasText(lines[i])) {
                return lines[i].trim();
            }
        }
        return "";
    }

    private static String removeFirstLine(String t) {
        if (t == null) {
            return "";
        }
        int idx = t.indexOf('\n');
        if (idx < 0) {
            return "";
        }
        return t.substring(idx + 1).trim();
    }
}
