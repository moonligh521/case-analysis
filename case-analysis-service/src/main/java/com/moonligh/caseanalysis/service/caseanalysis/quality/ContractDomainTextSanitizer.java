package com.moonligh.caseanalysis.service.caseanalysis.quality;

import java.util.regex.Pattern;
import org.springframework.util.StringUtils;

/** 非建设工程采购/买卖合同：剔除商品房解释与民法典 799 污染文本。 */
public final class ContractDomainTextSanitizer {

    private static final Pattern CIVIL_799 = Pattern.compile("民法典.{0,8}(?:第?七百九十九条|799条)");
    private static final Pattern COMMODITY = Pattern.compile("最高人民法院关于审理商品房买卖合同纠纷案件适用法律若干问题的解释|商品房买卖合同纠纷案件适用法律");

    private ContractDomainTextSanitizer() {}

    public static String scrub(String text, boolean construction) {
        if (!StringUtils.hasText(text) || construction) {
            return text;
        }
        String cleaned = CIVIL_799.matcher(text).replaceAll("（已剔除与本案无关的建设工程条款）");
        cleaned = COMMODITY.matcher(cleaned).replaceAll("（已剔除商品房解释）");
        return cleaned;
    }

    public static boolean constructionContext(String text) {
        String t = text == null ? "" : text;
        return t.contains("建设工程") || t.contains("施工合同") || t.contains("承包人") || t.contains("发包人");
    }
}
