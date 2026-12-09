package com.moonligh.caseanalysis.infra.docparse;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.springframework.util.StringUtils;

/**
 * 高重复扫描工具水印：全文只在摘要开头记一次，页内正文省略。
 * <p>通用工具名识别，不含案由/当事人特判。
 */
public final class RepeatedScanToolAnalyzer {

    private record ToolDef(Pattern pattern, String canonical) {}

    private static final List<ToolDef> TOOLS = List.of(
            new ToolDef(Pattern.compile("扫描全能王"), "扫描全能王"),
            new ToolDef(Pattern.compile("(?i)camscanner"), "CamScanner"),
            new ToolDef(Pattern.compile("扫描宝"), "扫描宝"),
            new ToolDef(Pattern.compile("迅捷PDF|迅捷扫描"), "迅捷PDF"),
            new ToolDef(Pattern.compile("福昕扫描|Foxit\\s*Scan"), "福昕扫描"),
            new ToolDef(Pattern.compile("(?i)office\\s*lens|微软扫描"), "Office Lens"),
            new ToolDef(Pattern.compile("夸克扫描"), "夸克扫描"),
            new ToolDef(Pattern.compile("(?i)scanned\\s*by\\s+([A-Za-z0-9._\\-]{2,40})"), "Scanned by"));

    private RepeatedScanToolAnalyzer() {}

    /**
     * 统计各工具名命中页数；达到高重复阈值时生成开头说明（仅一条/工具）。
     *
     * @param pageTotal 文件总页（用于比例阈值）
     */
    public static List<String> headerNotes(List<RecognizedPage> pages, int pageTotal) {
        if (pages == null || pages.isEmpty()) {
            return List.of();
        }
        Map<String, Integer> pageHits = new LinkedHashMap<>();
        for (RecognizedPage p : pages) {
            String blob = joinRaw(p);
            if (!StringUtils.hasText(blob)) {
                continue;
            }
            for (ToolDef def : TOOLS) {
                if (!def.pattern().matcher(blob).find()) {
                    continue;
                }
                String name = canonicalName(def, blob);
                pageHits.merge(name, 1, Integer::sum);
            }
        }
        int total = Math.max(1, pageTotal > 0 ? pageTotal : pages.size());
        int minPages = Math.max(3, (int) Math.ceil(total * 0.15));
        List<String> notes = new ArrayList<>();
        for (Map.Entry<String, Integer> e : pageHits.entrySet()) {
            int hits = e.getValue();
            if (hits < minPages && hits < 5) {
                continue;
            }
            notes.add(e.getKey() + "（扫描工具水印，约 " + hits + " 页重复出现，正文中已省略）");
        }
        return notes;
    }

    private static String canonicalName(ToolDef def, String blob) {
        if (!"Scanned by".equals(def.canonical())) {
            return def.canonical();
        }
        Matcher m = def.pattern().matcher(blob);
        if (m.find() && m.groupCount() >= 1 && StringUtils.hasText(m.group(1))) {
            return "Scanned by " + m.group(1).trim();
        }
        return def.canonical();
    }

    private static String joinRaw(RecognizedPage p) {
        StringBuilder sb = new StringBuilder();
        append(sb, p.getNativeText());
        append(sb, p.getOcrText());
        append(sb, p.getMergedText());
        return sb.toString();
    }

    private static void append(StringBuilder sb, String s) {
        if (!StringUtils.hasText(s)) {
            return;
        }
        if (sb.length() > 0) {
            sb.append('\n');
        }
        sb.append(s);
    }

    /** 单页文本是否像「几乎只有工具水印」——供测试与调试 */
    static boolean looksLikeToolOnlyLine(String line) {
        if (!StringUtils.hasText(line)) {
            return false;
        }
        String t = line.trim().toLowerCase(Locale.ROOT);
        return t.equals("扫描全能王")
                || t.equals("camscanner")
                || t.equals("created")
                || t.equals("扫描宝");
    }
}
