package com.moonligh.caseanalysis.infra.docparse;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import org.springframework.util.StringUtils;

/**
 * 面向用户的识别提示：仅保留异常页及原因；过滤缓存命中、页数截断等程序内部说明。
 */
public final class RecognitionUserWarnings {

    private RecognitionUserWarnings() {}

    /** 是否为可展示给用户的异常页提示。 */
    public static boolean isUserFacing(String warning) {
        if (!StringUtils.hasText(warning)) {
            return false;
        }
        String w = warning.trim();
        if (w.contains("【缓存命中】") || w.contains("缓存命中")) {
            return false;
        }
        if (w.contains("maxPdfPages") || w.contains("本次仅识别前") || w.contains("本次只识别前")) {
            return false;
        }
        if ((w.contains("识别摘要超过") || w.contains("附件「")) && w.contains("已截断")) {
            return false;
        }
        if (w.contains("专名变体") || w.startsWith("疑似同一专名")) {
            return false;
        }
        if (w.contains("部分页面未能完整识别") || w.contains("部分页未能完整识别")) {
            return false;
        }
        if (w.contains("Paddle") || w.contains("DashScope 兜底") || w.contains("已用 DashScope")) {
            return false;
        }
        if (w.contains("recognize-pipeline-version") || w.contains("识别指纹")) {
            return false;
        }
        return w.contains("异常页")
                || w.contains("未能识别出可用文字")
                || w.contains("未能识别出有效文字")
                || w.contains("未能识别出有效文字");
    }

    /** 过滤并去重，保持顺序。 */
    public static List<String> filter(List<String> warnings) {
        if (warnings == null || warnings.isEmpty()) {
            return List.of();
        }
        Set<String> seen = new LinkedHashSet<>();
        List<String> out = new ArrayList<>();
        boolean hasAbnormalTagged = false;
        for (String w : warnings) {
            if (!isUserFacing(w)) {
                continue;
            }
            String t = w.trim();
            if (t.startsWith("【异常页】")) {
                hasAbnormalTagged = true;
            }
            if (seen.add(t)) {
                out.add(t);
            }
        }
        if (hasAbnormalTagged) {
            out.removeIf(w -> w.startsWith("异常页（空/未识别）") || w.startsWith("异常页（空/未识别）："));
        }
        return List.copyOf(out);
    }

    /**
     * 将可能已拼接的 message 拆成条目再过滤（兼容历史缓存命中文案混在同一字段）。
     */
    public static List<String> fromJoinedOrList(String joined, List<String> list) {
        if (list != null && !list.isEmpty()) {
            return filter(list);
        }
        if (!StringUtils.hasText(joined)) {
            return List.of();
        }
        String[] parts = joined.trim()
                .split("(?=【|异常页（|文件共|疑似同一|部分页面未能|附件「)");
        return filter(Arrays.asList(parts));
    }

    public static String join(List<String> warnings) {
        List<String> filtered = filter(warnings);
        if (filtered.isEmpty()) {
            return null;
        }
        return String.join(" ", filtered);
    }
}
