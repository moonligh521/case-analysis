package com.moonligh.caseanalysis.infra.docparse;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.springframework.util.StringUtils;

/**
 * txt / md → 逻辑节（语义边界 + 重叠，避免条款中断）。
 */
public final class PlainTextSectionSplitter {

    private static final Pattern MD_HEADING = Pattern.compile("(?m)^(#{1,6})\\s+(.+)$");
    private static final Pattern MD_TABLE_BLOCK =
            Pattern.compile("(?ms)(?:^\\|[^\\n]+\\|\\s*\\n)+(?:^\\|\\s*:?-{3,}.*?\\|\\s*\\n)?(?:^\\|[^\\n]+\\|\\s*\\n)*");

    private PlainTextSectionSplitter() {}

    public static List<SectionDraft> splitTxt(String raw, int sectionChars) {
        return splitTxt(raw, sectionChars, Math.max(80, sectionChars / 8));
    }

    public static List<SectionDraft> splitTxt(String raw, int sectionChars, int overlapChars) {
        List<String> parts = SemanticOverlapSplitter.split(raw, sectionChars, overlapChars);
        List<SectionDraft> out = new ArrayList<>();
        int idx = 1;
        for (String chunk : parts) {
            if (StringUtils.hasText(chunk)) {
                out.add(SectionDraft.ok("第" + idx + "节", PageLayoutKind.PLAIN_TEXT, PageRoute.TEXT, chunk));
                idx++;
            }
        }
        return out;
    }

    public static List<SectionDraft> splitMarkdown(String raw, int sectionChars) {
        return splitMarkdown(raw, sectionChars, Math.max(80, sectionChars / 8));
    }

    public static List<SectionDraft> splitMarkdown(String raw, int sectionChars, int overlapChars) {
        String text = SemanticOverlapSplitter.normalize(raw);
        if (!StringUtils.hasText(text)) {
            return List.of();
        }
        List<SectionDraft> out = new ArrayList<>();
        Matcher head = MD_HEADING.matcher(text);
        List<int[]> cuts = new ArrayList<>();
        while (head.find()) {
            cuts.add(new int[] {head.start(), head.end(), 0});
        }
        if (cuts.isEmpty()) {
            return splitWithTables(text, sectionChars, overlapChars, out);
        }
        for (int c = 0; c < cuts.size(); c++) {
            int start = cuts.get(c)[0];
            int end = c + 1 < cuts.size() ? cuts.get(c + 1)[0] : text.length();
            String block = text.substring(start, end).trim();
            if (!StringUtils.hasText(block)) {
                continue;
            }
            String title = firstHeadingTitle(block);
            splitBlockIntoSections(block, title, sectionChars, overlapChars, out);
        }
        if (cuts.get(0)[0] > 0) {
            String preamble = text.substring(0, cuts.get(0)[0]).trim();
            if (StringUtils.hasText(preamble)) {
                List<SectionDraft> pre = new ArrayList<>();
                splitBlockIntoSections(preamble, "前言", sectionChars, overlapChars, pre);
                out.addAll(0, pre);
            }
        }
        return out;
    }

    private static List<SectionDraft> splitWithTables(
            String text, int sectionChars, int overlapChars, List<SectionDraft> sink) {
        splitBlockIntoSections(text, "正文", sectionChars, overlapChars, sink);
        return sink;
    }

    private static void splitBlockIntoSections(
            String block, String title, int sectionChars, int overlapChars, List<SectionDraft> out) {
        Matcher tm = MD_TABLE_BLOCK.matcher(block);
        int last = 0;
        int part = 1;
        while (tm.find()) {
            String before = block.substring(last, tm.start()).trim();
            if (StringUtils.hasText(before)) {
                for (SectionDraft s : splitTxt(before, sectionChars, overlapChars)) {
                    String label = part == 1 ? title : title + "#" + part;
                    out.add(SectionDraft.ok(label, PageLayoutKind.PLAIN_TEXT, PageRoute.TEXT, s.text()));
                    part++;
                }
            }
            String table = tm.group().trim();
            out.add(SectionDraft.ok(title + "·表", PageLayoutKind.TABLE, PageRoute.TEXT, table));
            last = tm.end();
            part++;
        }
        String rest = block.substring(last).trim();
        if (StringUtils.hasText(rest)) {
            if (part == 1 && rest.equals(block.trim()) && rest.length() <= Math.max(500, sectionChars)) {
                out.add(SectionDraft.ok(title, PageLayoutKind.PLAIN_TEXT, PageRoute.TEXT, rest));
            } else {
                for (SectionDraft s : splitTxt(rest, sectionChars, overlapChars)) {
                    out.add(SectionDraft.ok(
                            title + (part > 1 ? "#" + part : ""), PageLayoutKind.PLAIN_TEXT, PageRoute.TEXT, s.text()));
                    part++;
                }
            }
        }
    }

    private static String firstHeadingTitle(String block) {
        Matcher m = MD_HEADING.matcher(block);
        if (m.find()) {
            return m.group(2).trim();
        }
        return "章节";
    }
}
