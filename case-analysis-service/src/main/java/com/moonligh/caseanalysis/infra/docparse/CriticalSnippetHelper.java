package com.moonligh.caseanalysis.infra.docparse;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.springframework.util.StringUtils;

/**
 * 通用关键片段抽取与摘要窗口（禁止当事人/案由词典）。
 * <p>用于 digest：避免「页内有关键条款，截头摘要却丢掉」。
 */
public final class CriticalSnippetHelper {

    /**
     * 退出/返还/费用/期限等条款信号 + 四位及以上金额数字（含千分位）+ ISO 日期。
     */
    private static final Pattern CRITICAL = Pattern.compile(
            "不予返还|不予退还|自愿退出|提前\\s*\\d{1,3}\\s*天|合作费用|服务支持费用"
                    + "|合同期限|签订日期|一式[两贰]份"
                    + "|\\d{1,3}(?:,\\d{3})+(?:\\.\\d+)?\\s*元?"
                    + "|\\d{4,7}\\s*元"
                    + "|\\d{4}-\\d{2}-\\d{2}");

    private CriticalSnippetHelper() {}

    public static boolean containsCritical(String text) {
        return StringUtils.hasText(text) && CRITICAL.matcher(text).find();
    }

    /**
     * 摘要时优先保留首个关键命中附近窗口；无命中则截头。
     */
    public static String summarizePreferCritical(String text, int max) {
        String t = text == null ? "" : text.trim().replaceAll("\\s+", " ");
        if (t.length() <= max) {
            return t;
        }
        if (max < 24) {
            return t.substring(0, Math.max(0, max)) + (t.length() > max ? "…" : "");
        }
        Matcher m = CRITICAL.matcher(t);
        if (!m.find()) {
            return t.substring(0, max) + "…";
        }
        int start = m.start();
        int pad = Math.max(16, max / 5);
        int from = Math.max(0, start - pad);
        int to = Math.min(t.length(), from + max);
        if (to - from < max) {
            from = Math.max(0, to - max);
        }
        String slice = t.substring(from, to);
        StringBuilder sb = new StringBuilder();
        if (from > 0) {
            sb.append('…');
        }
        sb.append(slice);
        if (to < t.length()) {
            sb.append('…');
        }
        String out = sb.toString();
        if (out.length() > max + 2) {
            return out.substring(0, max) + "…";
        }
        return out;
    }

    /** 单页文本，供 {@link #missingSnippets} 使用（不依赖 RecognizedPage）。 */
    public record PageTextSource(int pageNo, String text) {}

    /**
     * 从各页抽取尚未出现在 digest 中的关键短句，供保底追加。
     */
    public static List<String> missingSnippets(
            List<PageTextSource> pages, String alreadyInDigest, int maxSnippets, int snipLen) {
        Set<String> out = new LinkedHashSet<>();
        String digest = alreadyInDigest == null ? "" : alreadyInDigest;
        int lim = Math.max(1, maxSnippets);
        int len = Math.max(24, snipLen);
        if (pages == null) {
            return List.of();
        }
        for (PageTextSource p : pages) {
            if (p == null) {
                continue;
            }
            String text = compactWhitespace(p.text());
            if (!StringUtils.hasText(text)) {
                continue;
            }
            Matcher m = CRITICAL.matcher(text);
            while (m.find() && out.size() < lim) {
                String hit = m.group().replaceAll("\\s+", "");
                if (digest.contains(hit) || digestContainsLoose(digest, hit)) {
                    continue;
                }
                int from = Math.max(0, m.start() - 12);
                int to = Math.min(text.length(), m.end() + len);
                String snip = text.substring(from, to).replaceAll("\\s+", " ").trim();
                if (snip.length() > len + 20) {
                    snip = snip.substring(0, len + 20) + "…";
                }
                if (StringUtils.hasText(snip) && !digest.contains(snip.substring(0, Math.min(20, snip.length())))) {
                    out.add("第" + p.pageNo() + "页：" + snip);
                }
            }
        }
        return new ArrayList<>(out);
    }

    private static String compactWhitespace(String raw) {
        if (!StringUtils.hasText(raw)) {
            return "";
        }
        return raw.trim().replaceAll("\\s+", " ");
    }

    private static boolean digestContainsLoose(String digest, String hit) {
        if (!StringUtils.hasText(hit)) {
            return true;
        }
        // 「提前 30 天」vs「提前30天」
        String compactDigest = digest.replaceAll("\\s+", "");
        String compactHit = hit.replaceAll("\\s+", "");
        return compactDigest.contains(compactHit);
    }
}
