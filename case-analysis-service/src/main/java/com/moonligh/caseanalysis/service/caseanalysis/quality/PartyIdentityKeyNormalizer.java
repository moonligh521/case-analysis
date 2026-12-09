package com.moonligh.caseanalysis.service.caseanalysis.quality;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.text.Normalizer;
import java.util.HexFormat;
import java.util.Locale;
import java.util.regex.Pattern;
import org.springframework.util.StringUtils;

/**
 * 主体同一性幂等键标准化：不得因地域相同、后缀相同或互相包含而自动合并不同字号。
 */
public final class PartyIdentityKeyNormalizer {

    private static final Pattern CONTEXT_WORDS = Pattern.compile(
            "(甲方|乙方|丙方|发包人|承包人|项目|合同|公司名称|单位名称)");
    private static final Pattern CORP_SUFFIX = Pattern.compile(
            "(股份有限公司|有限责任公司|有限公司|集团有限公司|集团公司|公司)$");
    private static final Pattern PUNCT = Pattern.compile("[\\p{Punct}\\s·•　]+");

    private PartyIdentityKeyNormalizer() {}

    public static String normalize(String name) {
        if (!StringUtils.hasText(name)) {
            return "";
        }
        String s = Normalizer.normalize(name.trim(), Normalizer.Form.NFKC);
        s = s.replace('\u3000', ' ');
        s = CONTEXT_WORDS.matcher(s).replaceAll("");
        s = PUNCT.matcher(s).replaceAll("");
        s = CORP_SUFFIX.matcher(s).replaceFirst("");
        return s.toLowerCase(Locale.ROOT);
    }

    /** 显示用：仅做 NFKC/空白，保留公司后缀。 */
    public static String displayClean(String name) {
        if (!StringUtils.hasText(name)) {
            return "";
        }
        String s = Normalizer.normalize(name.trim(), Normalizer.Form.NFKC);
        return s.replaceAll("\\s+", "").trim();
    }

    public static String idempotencyKey(
            String sessionId,
            String factRevision,
            String normalizedCandidate,
            String normalizedKnown,
            String partyRole) {
        String raw = String.join(
                "|",
                nullToEmpty(sessionId),
                nullToEmpty(factRevision),
                nullToEmpty(normalizedCandidate),
                nullToEmpty(normalizedKnown),
                nullToEmpty(partyRole));
        return sha256(raw);
    }

    private static String nullToEmpty(String s) {
        return s == null ? "" : s.trim();
    }

    private static String sha256(String raw) {
        try {
            MessageDigest md = MessageDigest.getInstance("SHA-256");
            return HexFormat.of().formatHex(md.digest(raw.getBytes(StandardCharsets.UTF_8)));
        } catch (Exception e) {
            return Integer.toHexString(raw.hashCode());
        }
    }
}
