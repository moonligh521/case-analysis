package com.moonligh.caseanalysis.infra.docparse;

import java.util.regex.Pattern;
import org.springframework.util.StringUtils;

/**
 * 通用主体残缺检测（E4）：空格断字、「限公司」缺「有」等。
 * <p>禁止当事人词典 / 文件名特判。
 */
public final class TruncatedEntityDetector {

    /** 「合肥 有限公司」「苏州　有限公司」 */
    private static final Pattern GAP_BEFORE_YOUXIAN =
            Pattern.compile("[\\u4e00-\\u9fff]{1,8}\\s{1,}有限公司");
    /** 「苏州 限公司」缺「有」 */
    private static final Pattern GAP_BEFORE_XIAN =
            Pattern.compile("[\\u4e00-\\u9fff]{1,8}\\s{1,}限公司");
    private static final Pattern COMPANY_PREFIX =
            Pattern.compile("([\\u4e00-\\u9fff]{1,20})\\s*有限公司");
    /** 表头形态：到货/验收单据常用字段 */
    static final Pattern FORM_HEADER = Pattern.compile(
            "验收单位|供货单位|收货单位|收货地址|接收人|供货负责人|到货验收|验收结论|验收单");

    private TruncatedEntityDetector() {}

    public static boolean hasTruncatedCompany(String text) {
        if (!StringUtils.hasText(text)) {
            return false;
        }
        return GAP_BEFORE_YOUXIAN.matcher(text).find() || GAP_BEFORE_XIAN.matcher(text).find();
    }

    public static boolean hasFormHeader(String text) {
        return StringUtils.hasText(text) && FORM_HEADER.matcher(text).find();
    }

    /** 补刀文本是否明显更完整（无残缺且仍含有限公司类后缀）。 */
    public static boolean looksMoreComplete(String before, String patch) {
        if (!StringUtils.hasText(patch)) {
            return false;
        }
        if (hasTruncatedCompany(patch)) {
            return false;
        }
        String n = patch.replaceAll("\\s+", "");
        if (!(n.contains("有限公司") || n.contains("股份有限公司") || n.contains("集团有限公司"))) {
            return false;
        }
        // 拒绝「苏州三有限公司」这类单字臆补；至少多出 2 个汉字才算补全。
        return longestCompanyPrefixLen(patch) - longestCompanyPrefixLen(before) >= 2;
    }

    static int longestCompanyPrefixLen(String text) {
        if (!StringUtils.hasText(text)) {
            return 0;
        }
        var m = COMPANY_PREFIX.matcher(text);
        int best = 0;
        while (m.find()) {
            best = Math.max(best, m.group(1).length());
        }
        return best;
    }
}
