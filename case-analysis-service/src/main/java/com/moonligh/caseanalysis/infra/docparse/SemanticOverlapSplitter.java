package com.moonligh.caseanalysis.infra.docparse;

import java.util.ArrayList;
import java.util.List;
import org.springframework.util.StringUtils;

/**
 * 语义重叠切窗：在段落/句子边界切开，相邻窗保留 overlap，避免条款语义中断。
 */
public final class SemanticOverlapSplitter {

    private SemanticOverlapSplitter() {}

    /**
     * @param windowSize 目标窗长（字符）
     * @param overlap 相邻窗重叠字符数（建议 window 的 10%–25%）
     */
    public static List<String> split(String raw, int windowSize, int overlap) {
        String text = normalize(raw);
        if (!StringUtils.hasText(text)) {
            return List.of();
        }
        int size = Math.max(200, windowSize);
        int ov = Math.max(0, Math.min(size / 2, overlap));
        List<String> out = new ArrayList<>();
        int start = 0;
        while (start < text.length()) {
            int softEnd = Math.min(text.length(), start + size);
            int end = softEnd < text.length() ? findBreak(text, start, softEnd) : softEnd;
            if (end <= start) {
                end = softEnd;
            }
            String chunk = text.substring(start, end).trim();
            if (StringUtils.hasText(chunk)) {
                out.add(chunk);
            }
            if (end >= text.length()) {
                break;
            }
            int next = Math.max(start + 1, end - ov);
            next = snapForwardToBoundary(text, next, end);
            if (next <= start) {
                next = end;
            }
            start = next;
        }
        return out;
    }

    /** 在 (start, softEnd] 内尽量落到段落/句子/行边界。 */
    static int findBreak(String text, int start, int softEnd) {
        int minPos = start + Math.max(40, (softEnd - start) / 3);
        // 1) 空行（段落）
        int p = text.lastIndexOf("\n\n", softEnd);
        if (p >= minPos) {
            return p + 2;
        }
        // 2) 中文句末
        int s = lastIndexOfAny(text, minPos, softEnd, '。', '！', '？', '；', '…');
        if (s >= minPos) {
            return s + 1;
        }
        // 3) 英文句末
        s = lastIndexOfAny(text, minPos, softEnd, '.', '!', '?', ';');
        if (s >= minPos) {
            return s + 1;
        }
        // 4) 换行
        int nl = text.lastIndexOf('\n', softEnd);
        if (nl >= minPos) {
            return nl + 1;
        }
        // 5) 逗号/顿号（弱边界）
        s = lastIndexOfAny(text, minPos, softEnd, '，', '、', ',');
        if (s >= minPos) {
            return s + 1;
        }
        return softEnd;
    }

    /** 重叠起点尽量落到边界后，避免从字中间开始。 */
    static int snapForwardToBoundary(String text, int pos, int limit) {
        if (pos <= 0 || pos >= text.length()) {
            return pos;
        }
        // 已在空白/标点后
        char prev = text.charAt(pos - 1);
        if (isBoundaryChar(prev) || Character.isWhitespace(prev)) {
            return pos;
        }
        int maxLook = Math.min(limit, pos + 80);
        for (int i = pos; i < maxLook; i++) {
            char c = text.charAt(i);
            if (isBoundaryChar(c) || c == '\n') {
                return i + 1;
            }
        }
        return pos;
    }

    private static boolean isBoundaryChar(char c) {
        return c == '。'
                || c == '！'
                || c == '？'
                || c == '；'
                || c == '…'
                || c == '.'
                || c == '!'
                || c == '?'
                || c == ';'
                || c == '，'
                || c == '、'
                || c == ',';
    }

    private static int lastIndexOfAny(String text, int fromInclusive, int toInclusive, char... chars) {
        for (int i = Math.min(toInclusive, text.length() - 1); i >= fromInclusive; i--) {
            char c = text.charAt(i);
            for (char t : chars) {
                if (c == t) {
                    return i;
                }
            }
        }
        return -1;
    }

    static String normalize(String raw) {
        if (raw == null) {
            return "";
        }
        return raw.replace("\r\n", "\n").replace('\r', '\n');
    }
}
