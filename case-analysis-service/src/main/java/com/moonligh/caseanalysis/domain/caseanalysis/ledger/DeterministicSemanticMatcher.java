package com.moonligh.caseanalysis.domain.caseanalysis.ledger;

import java.util.List;
import java.util.Locale;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

/** Chinese occurrence matcher that separates facts from negations, denials and contractual terms. */
@Component
public class DeterministicSemanticMatcher {
    private static final List<String> MULTI_NEGATIONS =
            List.of("尚未", "并非", "不是", "没有", "无人", "否认", "不认可", "不存在");
    private static final List<String> CONDITIONS =
            List.of("约定", "应当", "应于", "计划", "拟", "若", "如果", "如未", "条件", "前提",
                    "要求", "请求", "主张", "诉请", "催促", "敦促");

    public Relation match(String text, List<String> keywords) {
        return match(text, keywords, "OCCURRENCE");
    }

    public Relation match(String text, List<String> keywords, String matchMode) {
        if (!StringUtils.hasText(text) || keywords == null) return Relation.NONE;
        String normalized = text.toLowerCase(Locale.ROOT).replaceAll("\\s+", "");
        boolean adverse = false;
        for (String rawKeyword : keywords) {
            if (!StringUtils.hasText(rawKeyword)) continue;
            String keyword = rawKeyword.toLowerCase(Locale.ROOT).replaceAll("\\s+", "");
            int from = 0;
            while ((from = normalized.indexOf(keyword, from)) >= 0) {
                int left = Math.max(0, from - 10);
                int right = Math.min(normalized.length(), from + keyword.length() + 8);
                String prefix = normalized.substring(left, from);
                String suffix = normalized.substring(from + keyword.length(), right);
                if (isAdverse(prefix)) {
                    adverse = true;
                    from += keyword.length();
                    continue;
                }
                if (!"TERM".equalsIgnoreCase(matchMode) && isConditional(prefix, suffix)) {
                    from += keyword.length();
                    continue;
                }
                return Relation.SUPPORT;
            }
        }
        return adverse ? Relation.ADVERSE : Relation.NONE;
    }

    public boolean mentions(String text, List<String> keywords) {
        if (!StringUtils.hasText(text) || keywords == null) return false;
        String normalized = text.toLowerCase(Locale.ROOT).replaceAll("\\s+", "");
        return keywords.stream()
                .filter(StringUtils::hasText)
                .map(value -> value.toLowerCase(Locale.ROOT).replaceAll("\\s+", ""))
                .anyMatch(normalized::contains);
    }

    private static boolean isConditional(String prefix, String suffix) {
        boolean term = CONDITIONS.stream().anyMatch(prefix::contains);
        return term || suffix.startsWith("后付款") || suffix.startsWith("后支付")
                || suffix.startsWith("为条件") || suffix.startsWith("时付款");
    }

    private static boolean isAdverse(String prefix) {
        String near = prefix.length() > 10 ? prefix.substring(prefix.length() - 10) : prefix;
        if (MULTI_NEGATIONS.stream().anyMatch(near::contains)) return true;
        return near.matches(".*未(?:能|曾|予以|实际|按约|完成|及时|依法)?$")
                || near.matches(".*无(?:人|法|任何)?$")
                || near.matches(".*不(?:曾|再|予以|能|应)?$");
    }

    public enum Relation {
        SUPPORT, ADVERSE, NONE
    }
}
