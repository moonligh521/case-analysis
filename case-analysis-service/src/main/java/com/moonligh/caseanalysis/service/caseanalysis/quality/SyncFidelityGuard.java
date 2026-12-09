package com.moonligh.caseanalysis.service.caseanalysis.quality;

import java.util.Collection;
import java.util.HashSet;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

/**
 * 同步摘要忠实度：摘要中点名的附件文件若不在上传集合，降级为 AI 推断表述。
 */
@Component
public class SyncFidelityGuard {

    private static final Pattern FILE_NAME = Pattern.compile(
            "([\\w\\u4e00-\\u9fff.（）()\\-—_]+)\\.(pdf|docx?|xlsx?|png|jpe?g|txt)",
            Pattern.CASE_INSENSITIVE);

    /**
     * @param summary           模型摘要
     * @param knownFileNames    已上传附件文件名（可含路径，仅比文件名）
     * @return 校正后摘要；无变更则原样返回
     */
    public String sanitizeSummary(String summary, Collection<String> knownFileNames) {
        if (!StringUtils.hasText(summary)) {
            return summary;
        }
        Set<String> known = normalizeNames(knownFileNames);
        if (known.isEmpty()) {
            return summary;
        }
        Matcher m = FILE_NAME.matcher(summary);
        StringBuffer sb = new StringBuffer();
        boolean changed = false;
        while (m.find()) {
            String full = m.group(0);
            String base = full.toLowerCase(Locale.ROOT);
            if (known.contains(base)) {
                m.appendReplacement(sb, Matcher.quoteReplacement(full));
                continue;
            }
            changed = true;
            String replacement = "（AI推断，未见上传附件「" + full + "」）";
            m.appendReplacement(sb, Matcher.quoteReplacement(replacement));
        }
        m.appendTail(sb);
        if (!changed) {
            return summary;
        }
        String out = sb.toString();
        if (!out.contains("AI推断") && !out.contains("用户陈述") && !out.contains("材料记载")) {
            out = "AI推断：" + out;
        }
        return out;
    }

    private static Set<String> normalizeNames(Collection<String> names) {
        Set<String> out = new HashSet<>();
        if (names == null) {
            return out;
        }
        for (String n : names) {
            if (!StringUtils.hasText(n)) {
                continue;
            }
            String t = n.trim().replace('\\', '/');
            int slash = t.lastIndexOf('/');
            if (slash >= 0 && slash + 1 < t.length()) {
                t = t.substring(slash + 1);
            }
            out.add(t.toLowerCase(Locale.ROOT));
        }
        return out;
    }
}
