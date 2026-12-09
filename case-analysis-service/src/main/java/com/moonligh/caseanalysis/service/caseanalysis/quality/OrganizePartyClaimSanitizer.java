package com.moonligh.caseanalysis.service.caseanalysis.quality;

import com.moonligh.caseanalysis.domain.caseanalysis.model.CaseOrganizeSnapshot;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.regex.Pattern;

/**
 * 案情梳理落库前清洗：当事人只保留干净名称；第三人仅保留明确主体；
 * claims 仅保留诉讼请求/明确主张，剔除抗辩与待核表述。
 */
public final class OrganizePartyClaimSanitizer {

    private static final Pattern PAREN_CN = Pattern.compile("（[^）]*）");
    private static final Pattern PAREN_EN = Pattern.compile("\\([^)]*\\)");
    private static final Pattern BRACKET_CN = Pattern.compile("［[^］]*］");
    private static final Pattern BRACKET_EN = Pattern.compile("\\[[^\\]]*\\]");
    private static final Pattern AMBIGUOUS_NAME =
            Pattern.compile("待核|未完整|未明确|可能为|全称未|身份及与本案|是否同一|不明");
    private static final Pattern VAGUE_THIRD = Pattern.compile("^(项目方|对方|相关方|第三人)$");
    private static final Pattern NON_CLAIM =
            Pattern.compile("可能抗辩|抗辩|待核|暂无明确诉求|身份及与本案关系待核|关系待核");

    private OrganizePartyClaimSanitizer() {}

    public static void sanitize(CaseOrganizeSnapshot snap) {
        if (snap == null) {
            return;
        }
        snap.setPlaintiffs(cleanParties(snap.getPlaintiffs(), false));
        snap.setDefendants(cleanParties(snap.getDefendants(), false));
        snap.setThirdParties(cleanParties(snap.getThirdParties(), true));
        snap.setClaims(cleanClaims(snap.getClaims()));
    }

    static List<String> cleanParties(List<String> raw, boolean third) {
        if (raw == null || raw.isEmpty()) {
            return new ArrayList<>();
        }
        LinkedHashSet<String> out = new LinkedHashSet<>();
        for (String item : raw) {
            if (item == null) {
                continue;
            }
            String original = item.trim();
            if (original.isEmpty()) {
                continue;
            }
            // 第三人：原文带待核/不明等则整项丢弃
            if (third && AMBIGUOUS_NAME.matcher(original).find()) {
                continue;
            }
            String name = cleanName(original);
            if (name.isEmpty()) {
                continue;
            }
            if (third && VAGUE_THIRD.matcher(name).find()) {
                continue;
            }
            out.add(name);
        }
        return new ArrayList<>(out);
    }

    static List<String> cleanClaims(List<String> raw) {
        if (raw == null || raw.isEmpty()) {
            return new ArrayList<>();
        }
        List<String> out = new ArrayList<>();
        for (String item : raw) {
            if (item == null) {
                continue;
            }
            String c = item.trim();
            if (c.isEmpty()) {
                continue;
            }
            if (NON_CLAIM.matcher(c).find()) {
                continue;
            }
            out.add(c);
        }
        return out;
    }

    static String cleanName(String raw) {
        if (raw == null) {
            return "";
        }
        String s = raw.trim();
        if (s.isEmpty()) {
            return "";
        }
        s = PAREN_CN.matcher(s).replaceAll("");
        s = PAREN_EN.matcher(s).replaceAll("");
        s = BRACKET_CN.matcher(s).replaceAll("");
        s = BRACKET_EN.matcher(s).replaceAll("");
        s = s.replaceAll("[\\s\\u00A0]+", " ").trim();
        return s;
    }
}
