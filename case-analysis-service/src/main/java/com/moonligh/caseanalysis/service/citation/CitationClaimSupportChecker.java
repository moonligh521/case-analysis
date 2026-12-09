package com.moonligh.caseanalysis.service.citation;

import java.util.EnumSet;
import java.util.Locale;
import java.util.Set;
import org.springframework.util.StringUtils;

/**
 * 根据「正文主张语境」与「条文要旨」判断引用是否支撑该主张（非案由黑名单）。
 */
public final class CitationClaimSupportChecker {

    public enum Theme {
        CONTRACT_FORMATION,
        REPAYMENT,
        OVERDUE_INTEREST,
        INTEREST_INTO_PRINCIPAL,
        RATE_LIMIT,
        GENERAL_BREACH,
        OTHER
    }

    private CitationClaimSupportChecker() {
    }

    /**
     * @return 冲突原因；无冲突返回 null
     */
    public static String conflictReason(String claimContext, String articleContent) {
        if (!StringUtils.hasText(claimContext) || !StringUtils.hasText(articleContent)) {
            return null;
        }
        Set<Theme> claimThemes = detectThemes(claimContext);
        Set<Theme> articleThemes = detectThemes(articleContent);
        if (claimThemes.isEmpty() || articleThemes.isEmpty()) {
            return null;
        }

        if (claimThemes.contains(Theme.OVERDUE_INTEREST)
                && articleThemes.contains(Theme.INTEREST_INTO_PRINCIPAL)
                && !articleThemes.contains(Theme.OVERDUE_INTEREST)) {
            return "引用条文要旨为利息转入本金，与正文主张的逾期利息计算不符";
        }

        if (claimThemes.contains(Theme.CONTRACT_FORMATION)
                && articleThemes.contains(Theme.INTEREST_INTO_PRINCIPAL)
                && !articleThemes.contains(Theme.CONTRACT_FORMATION)) {
            return "引用条文要旨与合同成立主张不符";
        }

        if (claimThemes.contains(Theme.OVERDUE_INTEREST)
                && !articleThemes.contains(Theme.OVERDUE_INTEREST)
                && !articleThemes.contains(Theme.GENERAL_BREACH)
                && !articleThemes.contains(Theme.REPAYMENT)
                && disjointSpecial(articleThemes)) {
            return "引用条文要旨无法支撑正文关于逾期利息的主张";
        }

        return null;
    }

    /**
     * 款/项与条文文本粗校验：仅在条文原文已出现明确款/项结构时比对。
     */
    public static String paragraphItemMismatch(String paragraphRaw, String itemRaw, String articleContent) {
        if (!StringUtils.hasText(articleContent)) {
            return null;
        }
        if (StringUtils.hasText(paragraphRaw)
                && hasExplicitParagraphLabels(articleContent)
                && !paragraphPresent(articleContent, paragraphRaw)) {
            return "引用写明第" + paragraphRaw + "款，但条文原文未见对应款结构";
        }
        if (StringUtils.hasText(itemRaw)
                && hasExplicitItemLabels(articleContent)
                && !itemPresent(articleContent, itemRaw)) {
            return "引用写明第" + itemRaw + "项，但条文原文未见对应项结构";
        }
        return null;
    }

    private static boolean hasExplicitParagraphLabels(String articleContent) {
        return articleContent.contains("第") && articleContent.contains("款");
    }

    private static boolean hasExplicitItemLabels(String articleContent) {
        return articleContent.contains("项") || articleContent.contains("（") || articleContent.contains("(");
    }

    private static boolean paragraphPresent(String articleContent, String paragraphRaw) {
        String pCn = "第" + paragraphRaw + "款";
        if (articleContent.contains(pCn)) {
            return true;
        }
        String digits = toArabicDigits(paragraphRaw);
        if (!StringUtils.hasText(digits)) {
            return false;
        }
        return articleContent.contains("第" + digits + "款");
    }

    private static boolean itemPresent(String articleContent, String itemRaw) {
        String iCn = "第" + itemRaw + "项";
        if (articleContent.contains(iCn)) {
            return true;
        }
        String digits = toArabicDigits(itemRaw);
        String cn = normalizeCnNumeral(itemRaw);
        if (articleContent.contains("（" + cn + "）")
                || articleContent.contains("(" + cn + ")")
                || articleContent.contains("（" + itemRaw + "）")) {
            return true;
        }
        if (StringUtils.hasText(digits)) {
            return articleContent.contains("（" + digits + "）")
                    || articleContent.contains("(" + digits + ")");
        }
        return false;
    }

    private static String toArabicDigits(String raw) {
        if (!StringUtils.hasText(raw)) {
            return "";
        }
        if (raw.chars().allMatch(Character::isDigit)) {
            return raw;
        }
        return switch (raw.trim()) {
            case "一", "壹" -> "1";
            case "二", "两", "贰" -> "2";
            case "三", "叁" -> "3";
            case "四", "肆" -> "4";
            case "五", "伍" -> "5";
            case "六", "陆" -> "6";
            case "七", "柒" -> "7";
            case "八", "捌" -> "8";
            case "九", "玖" -> "9";
            case "十", "拾" -> "10";
            default -> "";
        };
    }

    private static String normalizeCnNumeral(String raw) {
        String digits = toArabicDigits(raw);
        return switch (digits) {
            case "1" -> "一";
            case "2" -> "二";
            case "3" -> "三";
            case "4" -> "四";
            case "5" -> "五";
            case "6" -> "六";
            case "7" -> "七";
            case "8" -> "八";
            case "9" -> "九";
            case "10" -> "十";
            default -> raw;
        };
    }

    public static Set<Theme> detectThemes(String text) {
        String t = text == null ? "" : text.toLowerCase(Locale.ROOT);
        EnumSet<Theme> themes = EnumSet.noneOf(Theme.class);
        if (containsAny(t, "合同成立", "视为合同成立", "资金到达", "提供借款", "自借款人收到", "网上电子汇款",
                "银行转账", "交付借款")) {
            themes.add(Theme.CONTRACT_FORMATION);
        }
        if (containsAny(t, "返还借款", "归还借款", "按约定的期限返还", "偿还借款", "应当返还",
                "偿还本金", "归还本金", "未还本金", "尚欠本金", "拖欠借款", "未按约偿还", "未按约归还",
                "还款期限届满", "未按约足额")) {
            themes.add(Theme.REPAYMENT);
        }
        if (containsAny(t, "逾期利息", "逾期利率", "逾期还款", "贷款市场报价", "lpr",
                "未约定借期内利率", "未约定逾期利率", "资金占用期间利息", "逾期还款违约责任",
                "逾期未还款", "支付逾期利息")) {
            themes.add(Theme.OVERDUE_INTEREST);
        }
        if (containsAny(t, "利息计入", "计入后期借款本金", "重新出具债权凭证", "前期借款本息结算")) {
            themes.add(Theme.INTEREST_INTO_PRINCIPAL);
        }
        if (containsAny(t, "四倍", "利率保护", "不得超过", "司法保护上限")) {
            themes.add(Theme.RATE_LIMIT);
        }
        if (containsAny(t, "违约责任", "民事责任", "承担违约", "构成违约")) {
            themes.add(Theme.GENERAL_BREACH);
        }
        if (themes.isEmpty()) {
            themes.add(Theme.OTHER);
        }
        return themes;
    }

    /** 去掉 OTHER 后的主张主题。 */
    public static Set<Theme> meaningfulThemes(Set<Theme> themes) {
        EnumSet<Theme> out = EnumSet.noneOf(Theme.class);
        if (themes == null) {
            return out;
        }
        for (Theme t : themes) {
            if (t != null && t != Theme.OTHER) {
                out.add(t);
            }
        }
        return out;
    }

    /**
     * 局部语境是否空泛套话（如补引时的「依法成立的合同受法律保护」），此时应回退到全文主张判断。
     */
    public static boolean isVagueClaimContext(String claimContext) {
        if (!StringUtils.hasText(claimContext)) {
            return true;
        }
        return claimContext.contains("依法成立的合同")
                && (claimContext.contains("受法律保护") || claimContext.contains("全面履行自己的义务"));
    }

    /**
     * 条文能否支撑文书中的主张主题：有交集且不冲突。
     */
    public static boolean articleSupportsDraft(Set<Theme> draftThemes, String articleContent) {
        if (!StringUtils.hasText(articleContent)) {
            return false;
        }
        Set<Theme> draft = meaningfulThemes(draftThemes);
        if (draft.isEmpty()) {
            return false;
        }
        if (conflictReason(joinThemesAsPseudoContext(draft), articleContent) != null) {
            return false;
        }
        Set<Theme> article = meaningfulThemes(detectThemes(articleContent));
        if (article.isEmpty()) {
            return false;
        }
        for (Theme t : draft) {
            if (article.contains(t)) {
                return true;
            }
        }
        // 一般违约责任可弱支撑「还款/逾期」主张，但不得单独支撑且条文主题冲突已在上面拦截
        return article.contains(Theme.GENERAL_BREACH)
                && (draft.contains(Theme.REPAYMENT) || draft.contains(Theme.OVERDUE_INTEREST)
                || draft.contains(Theme.GENERAL_BREACH));
    }

    /**
     * 将主张主题还原为可做冲突检测的伪语境文本（供检索重排等复用）。
     */
    public static String joinThemesAsPseudoContextPublic(Set<Theme> themes) {
        return joinThemesAsPseudoContext(themes);
    }

    private static String joinThemesAsPseudoContext(Set<Theme> themes) {
        StringBuilder sb = new StringBuilder();
        for (Theme t : themes) {
            switch (t) {
                case CONTRACT_FORMATION -> sb.append("合同成立 资金到达 ");
                case REPAYMENT -> sb.append("返还借款 偿还本金 ");
                case OVERDUE_INTEREST -> sb.append("逾期利息 未约定逾期利率 贷款市场报价 ");
                case INTEREST_INTO_PRINCIPAL -> sb.append("利息计入后期借款本金 重新出具债权凭证 ");
                case RATE_LIMIT -> sb.append("利率四倍 ");
                case GENERAL_BREACH -> sb.append("违约责任 ");
                default -> {
                }
            }
        }
        return sb.toString();
    }

    private static boolean disjointSpecial(Set<Theme> articleThemes) {
        return articleThemes.contains(Theme.INTEREST_INTO_PRINCIPAL)
                || articleThemes.contains(Theme.RATE_LIMIT)
                || (articleThemes.size() == 1 && articleThemes.contains(Theme.OTHER));
    }

    private static boolean containsAny(String text, String... words) {
        for (String w : words) {
            if (text.contains(w.toLowerCase(Locale.ROOT))) {
                return true;
            }
        }
        return false;
    }
}
