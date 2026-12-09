package com.moonligh.caseanalysis.infra.pkulaw;

import java.util.ArrayList;
import java.util.List;
import org.springframework.util.StringUtils;

/**
 * 法条引用解析：支持嵌套书名号；多条顿号拆成多行。
 */
final class LawCitationParser {

    private LawCitationParser() {}

    record LawRow(String lawText, String lawName, String articleNo) {}

    /**
     * 将一行/一段裁判依据拆成独立法条行。
     * 支持：#^^# 分段、嵌套〈〉、《法》第x条、第y条。
     */
    static List<LawRow> expand(String raw) {
        List<LawRow> out = new ArrayList<>();
        if (!StringUtils.hasText(raw)) {
            return out;
        }
        for (String segment : splitSegments(raw.trim())) {
            if (!StringUtils.hasText(segment)) {
                continue;
            }
            out.addAll(expandOne(segment.trim()));
        }
        return out;
    }

    private static List<String> splitSegments(String raw) {
        String normalized = raw.replace("\r", "\n");
        List<String> parts = new ArrayList<>();
        for (String byHash : normalized.split("#\\^\\^#")) {
            for (String line : byHash.split("\n")) {
                if (StringUtils.hasText(line)) {
                    parts.add(line.trim());
                }
            }
        }
        return parts;
    }

    private static List<LawRow> expandOne(String text) {
        List<LawRow> out = new ArrayList<>();
        int[] span = findOuterBookTitle(text);
        String lawName;
        String rest;
        if (span == null) {
            lawName = null;
            rest = text;
        } else {
            lawName = text.substring(span[0] + 1, span[1]).trim();
            rest = text.substring(span[1] + 1).trim();
        }
        List<String> articles = splitArticles(rest);
        if (articles.isEmpty()) {
            String lawText = lawName != null ? "《" + lawName + "》" : text;
            out.add(new LawRow(lawText, lawName, null));
            return out;
        }
        for (String article : articles) {
            String lawText = lawName != null ? "《" + lawName + "》" + article : article;
            out.add(new LawRow(lawText, lawName, article));
        }
        return out;
    }

    /**
     * 找最外层书名号：[openIndex, closeIndex]。
     * 《…》内的〈…〉不提前结束外层。
     */
    static int[] findOuterBookTitle(String text) {
        int open = text.indexOf('《');
        char openCh = '《';
        char closeCh = '》';
        if (open < 0) {
            open = text.indexOf('〈');
            if (open < 0) {
                return null;
            }
            openCh = '〈';
            closeCh = '〉';
        }
        int depth = 0;
        for (int i = open; i < text.length(); i++) {
            char c = text.charAt(i);
            if (openCh == '《' && c == '〈') {
                i = skipInner(text, i, '〈', '〉');
                continue;
            }
            if (c == openCh) {
                depth++;
            } else if (c == closeCh) {
                depth--;
                if (depth == 0) {
                    return new int[] {open, i};
                }
            }
        }
        return null;
    }

    private static int skipInner(String text, int from, char open, char close) {
        int depth = 0;
        for (int i = from; i < text.length(); i++) {
            char c = text.charAt(i);
            if (c == open) {
                depth++;
            } else if (c == close) {
                depth--;
                if (depth == 0) {
                    return i;
                }
            }
        }
        return text.length() - 1;
    }

    /**
     * 按顿号/分号拆条；纯「第x款」并入前一条。
     */
    static List<String> splitArticles(String rest) {
        List<String> out = new ArrayList<>();
        if (!StringUtils.hasText(rest)) {
            return out;
        }
        String[] parts = rest.split("[、；;]");
        for (String part : parts) {
            String p = part.trim();
            if (!StringUtils.hasText(p)) {
                continue;
            }
            if (p.startsWith("及") || p.startsWith("和")) {
                p = p.substring(1).trim();
            }
            if (!StringUtils.hasText(p)) {
                continue;
            }
            if (isParagraphOnly(p) && !out.isEmpty()) {
                out.set(out.size() - 1, out.get(out.size() - 1) + p);
            } else {
                out.add(p);
            }
        }
        return out;
    }

    private static boolean isParagraphOnly(String p) {
        return p.matches("^第[一二三四五六七八九十百千零〇两0-9]+款.*");
    }
}
