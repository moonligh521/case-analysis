package com.moonligh.caseanalysis.service.caseanalysis.quality;

import com.moonligh.caseanalysis.domain.caseanalysis.model.SuggestedClaim;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Pattern;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

/** 诉请来源校验：仅用户明确主张进入 claims，AI 建议进入 suggestedClaims。 */
@Component
public class ClaimSourceValidator {

    private static final double USER_SIMILARITY = 0.70;
    private static final Pattern NON_TOKEN = Pattern.compile("[^\\p{IsHan}A-Za-z0-9]+");
    private static final List<String> FEE_MARKERS = List.of(
            "利息", "违约金", "资金占用损失", "诉讼费", "律师费", "保全费", "受理费");

    public record ModelClaim(String text, String source) {}

    public record ClaimValidationResult(List<String> claims, List<SuggestedClaim> suggestedClaims) {}

    public ClaimValidationResult validate(
            List<ModelClaim> modelClaims, String userSummary, List<String> currentUserClaims) {
        List<String> claims = new ArrayList<>();
        List<SuggestedClaim> suggested = new ArrayList<>();
        LinkedHashSet<String> claimSeen = new LinkedHashSet<>();
        String userCorpus = buildUserCorpus(userSummary, currentUserClaims);

        if (modelClaims == null) {
            return new ClaimValidationResult(claims, suggested);
        }
        for (ModelClaim mc : modelClaims) {
            if (mc == null || !StringUtils.hasText(mc.text())) {
                continue;
            }
            String text = stripBracket(mc.text().trim());
            String source = mc.source();
            boolean feeLike = containsFeeMarker(text);
            boolean userMentionsFee = feeLike && feeMarkerPresentInUser(text, userCorpus);
            boolean matchesUser = similarity(text, userCorpus) >= USER_SIMILARITY
                    || containsUserClaimSnippet(text, userCorpus)
                    || userMentionsFee;
            boolean amountMismatch = hasAmountMismatch(text, userCorpus);
            boolean userAssertion = "USER_ASSERTION".equalsIgnoreCase(source);

            if (amountMismatch) {
                suggested.add(toSuggestion(text, "诉请金额或对象与用户录入不匹配，待确认。"));
                PendingCheckMetrics.recordClaimSourceReclassified(
                        source == null ? "UNKNOWN" : source, "AI_SUGGESTION");
                continue;
            }

            if (userAssertion && matchesUser && (!feeLike || userMentionsFee)) {
                String labeled = text.startsWith("[") ? text : "[用户陈述] " + text;
                if (claimSeen.add(labeled)) {
                    claims.add(labeled);
                }
                continue;
            }

            if (feeLike && !userMentionsFee) {
                suggested.add(toSuggestion(text, "用户未明确提出费用类请求，仅作 AI 建议待确认。"));
                PendingCheckMetrics.recordClaimSourceReclassified(
                        source == null ? "UNKNOWN" : source, "AI_SUGGESTION");
                continue;
            }

            if (feeLike && userMentionsFee) {
                String labeled = text.startsWith("[") ? text : "[用户陈述] " + text;
                if (claimSeen.add(labeled)) {
                    claims.add(labeled);
                }
                continue;
            }

            if (!matchesUser || source == null || !"USER_ASSERTION".equalsIgnoreCase(source)) {
                suggested.add(toSuggestion(text, "无法匹配用户原文主张，降级为 AI 建议。"));
                PendingCheckMetrics.recordClaimSourceReclassified(
                        source == null ? "UNKNOWN" : source, "AI_SUGGESTION");
                continue;
            }

            suggested.add(toSuggestion(text, "诉请金额或对象与用户录入不匹配，待确认。"));
            PendingCheckMetrics.recordClaimSourceReclassified("USER_ASSERTION", "AI_SUGGESTION");
        }
        return new ClaimValidationResult(claims, suggested);
    }

    /** 兼容模型仍返回 string[] 的过渡路径。 */
    public ClaimValidationResult validateStrings(
            List<String> modelClaimTexts, String userSummary, List<String> currentUserClaims) {
        List<ModelClaim> modelClaims = new ArrayList<>();
        if (modelClaimTexts != null) {
            for (String text : modelClaimTexts) {
                if (!StringUtils.hasText(text)) {
                    continue;
                }
                String source = inferSource(text, userSummary, currentUserClaims);
                modelClaims.add(new ModelClaim(text, source));
            }
        }
        return validate(modelClaims, userSummary, currentUserClaims);
    }

    private static String inferSource(String text, String userSummary, List<String> currentUserClaims) {
        String corpus = buildUserCorpus(userSummary, currentUserClaims);
        String body = stripBracket(text);
        if (hasAmountMismatch(body, corpus)) {
            return "AI_SUGGESTION";
        }
        if (containsFeeMarker(body) && feeMarkerPresentInUser(body, corpus)) {
            return "USER_ASSERTION";
        }
        if (similarity(body, corpus) >= USER_SIMILARITY || containsUserClaimSnippet(body, corpus)) {
            if (containsFeeMarker(body) && !feeMarkerPresentInUser(body, corpus)) {
                return "AI_SUGGESTION";
            }
            return "USER_ASSERTION";
        }
        return "AI_SUGGESTION";
    }

    private static boolean hasAmountMismatch(String claimText, String userCorpus) {
        List<Long> claimAmounts = extractAmounts(claimText);
        List<Long> userAmounts = extractAmounts(userCorpus);
        if (claimAmounts.isEmpty() || userAmounts.isEmpty()) {
            return false;
        }
        for (Long amount : claimAmounts) {
            if (!userAmounts.contains(amount)) {
                return true;
            }
        }
        return false;
    }

    private static List<Long> extractAmounts(String text) {
        List<Long> out = new ArrayList<>();
        if (!StringUtils.hasText(text)) {
            return out;
        }
        java.util.regex.Matcher m = java.util.regex.Pattern
                .compile("(\\d+(?:\\.\\d+)?)\\s*万")
                .matcher(text);
        while (m.find()) {
            out.add(Math.round(Double.parseDouble(m.group(1)) * 10000));
        }
        m = java.util.regex.Pattern.compile("(\\d{2,})(?:\\s*元)?").matcher(text);
        while (m.find()) {
            String raw = m.group(1);
            // 忽略年份等
            if (raw.length() == 4 && raw.startsWith("20")) {
                continue;
            }
            out.add(Long.parseLong(raw));
        }
        return out;
    }

    private static SuggestedClaim toSuggestion(String text, String rationale) {
        SuggestedClaim sc = new SuggestedClaim();
        sc.setSuggestionId("SC:" + sha16(text));
        sc.setText(text);
        sc.setSource("AI_SUGGESTED");
        sc.setRationale(rationale);
        sc.setStatus("PENDING");
        return sc;
    }

    private static String buildUserCorpus(String userSummary, List<String> currentUserClaims) {
        StringBuilder sb = new StringBuilder();
        if (StringUtils.hasText(userSummary)) {
            sb.append(userSummary).append(' ');
        }
        if (currentUserClaims != null) {
            for (String c : currentUserClaims) {
                if (StringUtils.hasText(c)) {
                    sb.append(c).append(' ');
                }
            }
        }
        return sb.toString();
    }

    private static boolean containsFeeMarker(String text) {
        for (String m : FEE_MARKERS) {
            if (text.contains(m)) {
                return true;
            }
        }
        return false;
    }

    private static boolean feeMarkerPresentInUser(String claimText, String userCorpus) {
        for (String m : FEE_MARKERS) {
            if (claimText.contains(m) && userCorpus.contains(m)) {
                return true;
            }
        }
        return false;
    }

    private static boolean containsUserClaimSnippet(String claim, String userCorpus) {
        if (!StringUtils.hasText(claim) || !StringUtils.hasText(userCorpus)) {
            return false;
        }
        String nClaim = normalize(claim);
        String nUser = normalize(userCorpus);
        if (nClaim.length() >= 6 && nUser.contains(nClaim.substring(0, Math.min(12, nClaim.length())))) {
            return true;
        }
        // 常见欠款主张关键词共现
        return (nClaim.contains("欠") || nClaim.contains("支付") || nClaim.contains("货款") || nClaim.contains("合同款"))
                && (nUser.contains("欠") || nUser.contains("支付") || nUser.contains("货款") || nUser.contains("合同款")
                        || nUser.contains("诉请") || nUser.contains("请求"));
    }

    static double similarity(String left, String right) {
        Set<String> a = tokens(left);
        Set<String> b = tokens(right);
        if (a.isEmpty() || b.isEmpty()) {
            return 0;
        }
        int inter = 0;
        for (String t : a) {
            if (b.contains(t)) {
                inter++;
            }
        }
        int union = a.size() + b.size() - inter;
        return union == 0 ? 0 : (double) inter / union;
    }

    private static Set<String> tokens(String text) {
        String n = normalize(text);
        LinkedHashSet<String> out = new LinkedHashSet<>();
        for (String p : NON_TOKEN.split(n)) {
            if (p.length() >= 2) {
                out.add(p);
            }
        }
        for (int i = 0; i + 1 < n.length(); i++) {
            char a = n.charAt(i);
            char b = n.charAt(i + 1);
            if (Character.UnicodeScript.of(a) == Character.UnicodeScript.HAN
                    && Character.UnicodeScript.of(b) == Character.UnicodeScript.HAN) {
                out.add("" + a + b);
            }
        }
        return out;
    }

    private static String normalize(String text) {
        if (text == null) {
            return "";
        }
        return text.replaceAll("\\s+", "").toLowerCase(Locale.ROOT);
    }

    private static String stripBracket(String text) {
        if (text.startsWith("[")) {
            int end = text.indexOf(']');
            if (end > 0 && end + 1 < text.length()) {
                return text.substring(end + 1).trim();
            }
        }
        return text;
    }

    private static String sha16(String value) {
        try {
            byte[] bytes = MessageDigest.getInstance("SHA-256").digest(value.getBytes(StandardCharsets.UTF_8));
            StringBuilder out = new StringBuilder();
            for (byte b : bytes) {
                out.append(String.format("%02x", b));
            }
            return out.substring(0, 16);
        } catch (Exception e) {
            return Integer.toHexString(value.hashCode());
        }
    }
}
