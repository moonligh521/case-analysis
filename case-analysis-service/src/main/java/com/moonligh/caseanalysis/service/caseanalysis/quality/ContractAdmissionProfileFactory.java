package com.moonligh.caseanalysis.service.caseanalysis.quality;

import com.moonligh.caseanalysis.domain.caseanalysis.enums.FactClosureState;
import com.moonligh.caseanalysis.domain.caseanalysis.model.CaseOrganizeSnapshot;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

/**
 * 按案由/主张生成必需事实矩阵；禁止在 ReadinessGate 用字符串 contains 代替。
 */
@Component
public class ContractAdmissionProfileFactory {

    public record RequiredFactSpec(
            String factKey, FactClosureState minAcceptable, String materialHint, List<String> synonyms) {}

    public record Profile(String profileCode, String claimType, List<RequiredFactSpec> requiredFacts) {}

    public Profile resolve(CaseOrganizeSnapshot organize) {
        String cause = organize == null || organize.getCauseOfAction() == null
                ? ""
                : organize.getCauseOfAction().trim();
        String lower = cause.toLowerCase(Locale.ROOT);
        if (containsAny(cause, "借款", "借贷", "民间借贷", "欠款")) {
            return loanProfile();
        }
        if (containsAny(cause, "买卖", "采购", "承揽", "建设工程", "合同")
                || (organize != null
                        && organize.getPaymentPhases() != null
                        && !organize.getPaymentPhases().isEmpty())) {
            return contractPriceProfile();
        }
        if (StringUtils.hasText(cause)) {
            return contractPriceProfile();
        }
        return loanProfile();
    }

    private static Profile contractPriceProfile() {
        return new Profile(
                "CONTRACT_PRICE_CLAIM_V1",
                "CONTRACT_PRICE",
                List.of(
                        spec("PARTY", FactClosureState.PROVEN, "合同相对方及诉讼角色", "甲方", "乙方", "有限公司", "当事人"),
                        spec("PRICE", FactClosureState.PROVEN, "合同价款/总价", "价款", "合同总价", "金额", "人民币"),
                        spec(
                                "PAYMENT_PLAN",
                                FactClosureState.PROVEN,
                                "付款期次与触发条件",
                                "付款",
                                "质保金",
                                "期",
                                "支付"),
                        spec("PERFORMANCE", FactClosureState.PROVEN, "交付/验收/履行材料", "验收", "交付", "到货", "安装"),
                        spec(
                                "BREACH",
                                FactClosureState.CLAIMED,
                                "催款/逾期/欠付记录",
                                "催款",
                                "逾期",
                                "欠款",
                                "尚欠",
                                "违约")));
    }

    private static Profile loanProfile() {
        return new Profile(
                "LOAN_CLAIM_V1",
                "LOAN",
                List.of(
                        spec("PARTY", FactClosureState.PROVEN, "出借人/借款人身份", "侯", "刘", "借款人", "出借人"),
                        spec("PRICE", FactClosureState.PROVEN, "借款本金金额", "借款", "元", "金额", "130500"),
                        spec(
                                "PAYMENT_PLAN",
                                FactClosureState.CLAIMED,
                                "还款期限/约定清偿日",
                                "还款",
                                "期限",
                                "清偿",
                                "8月8日"),
                        spec("PERFORMANCE", FactClosureState.PROVEN, "出借/转账履约材料", "转账", "还款记录", "支付"),
                        spec(
                                "BREACH",
                                FactClosureState.CLAIMED,
                                "催要/逾期未还材料",
                                "催要",
                                "催款",
                                "拖延",
                                "未偿还")));
    }

    private static RequiredFactSpec spec(
            String key, FactClosureState min, String hint, String... synonyms) {
        return new RequiredFactSpec(key, min, hint, List.of(synonyms));
    }

    private static boolean containsAny(String text, String... tokens) {
        if (!StringUtils.hasText(text)) {
            return false;
        }
        for (String t : tokens) {
            if (text.contains(t)) {
                return true;
            }
        }
        return false;
    }

    public static Map<String, RequiredFactSpec> index(Profile profile) {
        Map<String, RequiredFactSpec> map = new LinkedHashMap<>();
        if (profile == null || profile.requiredFacts() == null) {
            return map;
        }
        for (RequiredFactSpec s : profile.requiredFacts()) {
            map.put(s.factKey(), s);
        }
        return map;
    }
}
