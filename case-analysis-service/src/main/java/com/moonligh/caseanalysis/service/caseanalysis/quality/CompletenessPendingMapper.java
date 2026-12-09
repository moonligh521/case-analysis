package com.moonligh.caseanalysis.service.caseanalysis.quality;

import com.moonligh.caseanalysis.domain.caseanalysis.enterprise.FactCompletenessReport;
import com.moonligh.caseanalysis.domain.caseanalysis.model.ContractPaymentPhase;
import com.moonligh.caseanalysis.domain.caseanalysis.model.PendingCheck;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

/** 将完整度提示映射为账本感知的待核项，避免与确定性缺口重复。 */
@Component
public class CompletenessPendingMapper {

    public List<PendingCheck> map(
            FactCompletenessReport completeness,
            List<String> facts,
            List<ContractPaymentPhase> paymentPhases,
            List<PendingCheck> existingPending) {
        List<PendingCheck> out = new ArrayList<>();
        if (completeness == null || completeness.getDirectedRetryHints() == null) {
            return out;
        }
        String factCorpus = join(facts);
        boolean hasFinalAcceptanceGap = hasCheck(existingPending, PendingCheckIds.FINAL_ACCEPTANCE_REPORT);
        boolean hasProject97 = hasCheck(existingPending, PendingCheckIds.PROJECT_PAYMENT_97);
        boolean hasInvoice = hasCheck(existingPending, PendingCheckIds.INVOICE_AND_DELIVERY);
        boolean hasPaidFlow = hasCheck(existingPending, PendingCheckIds.PAID_AMOUNT_FLOW);
        boolean hasContractCoverage = coversContractBasics(factCorpus, paymentPhases);
        boolean breachClaimed = claimsBreach(factCorpus, facts);

        for (String hint : completeness.getDirectedRetryHints()) {
            if (!StringUtils.hasText(hint)) {
                continue;
            }
            String key = hint.contains("：") ? hint.substring(0, hint.indexOf('：')) : hint;
            String action = hint.contains("：") ? hint.substring(hint.indexOf('：') + 1) : hint;
            String n = (key + action).toLowerCase(Locale.ROOT);

            if (isGeneralPerformanceHint(n) && hasFinalAcceptanceGap) {
                continue;
            }
            if (isGeneralContractSubjectHint(n) && hasContractCoverage) {
                continue;
            }
            if (isGeneralPaymentHint(n) && (hasProject97 || hasInvoice || hasPaidFlow)) {
                continue;
            }
            if (isBreachNoticeHint(n) && !breachClaimed) {
                continue;
            }
            PendingCheck existingSame = findSameTopic(existingPending, key, action);
            if (existingSame != null) {
                if (StringUtils.hasText(action) && StringUtils.hasText(existingSame.getImpact())
                        && !existingSame.getImpact().contains(action)) {
                    existingSame.setImpact(existingSame.getImpact() + "；" + action);
                }
                continue;
            }
            PendingCheck item = PendingCheckFactory.completenessHint(key, action);
            item.setSemanticTopic(normalizeTopic(key));
            out.add(item);
        }
        return out;
    }

    private static boolean isGeneralPerformanceHint(String n) {
        return (n.contains("交付") || n.contains("验收") || n.contains("开票") || n.contains("履行"))
                && (n.contains("补充") || n.contains("材料") || n.contains("完整"));
    }

    private static boolean isGeneralContractSubjectHint(String n) {
        return n.contains("合同标的") || n.contains("合同编号") || n.contains("核心义务")
                || (n.contains("主体") && n.contains("补充"));
    }

    private static boolean isGeneralPaymentHint(String n) {
        return n.contains("付款条件") || n.contains("付款材料") || n.contains("支付凭证") || n.contains("付款计划");
    }

    private static boolean isBreachNoticeHint(String n) {
        return n.contains("违约") || n.contains("通知") || n.contains("催告") || n.contains("解除");
    }

    private static boolean coversContractBasics(String factCorpus, List<ContractPaymentPhase> phases) {
        boolean hasSubject = factCorpus.contains("合同") || factCorpus.contains("采购") || factCorpus.contains("标的");
        boolean hasParty = factCorpus.contains("原告") || factCorpus.contains("被告")
                || factCorpus.contains("甲方") || factCorpus.contains("乙方") || factCorpus.contains("公司");
        boolean hasObligation = factCorpus.contains("付款") || factCorpus.contains("交付")
                || (phases != null && !phases.isEmpty());
        return hasSubject && hasParty && hasObligation;
    }

    private static boolean claimsBreach(String factCorpus, List<String> facts) {
        if (factCorpus.contains("违约金") || factCorpus.contains("解除") || factCorpus.contains("催告")) {
            return true;
        }
        if (facts == null) {
            return false;
        }
        for (String f : facts) {
            if (f != null && (f.contains("违约金") || f.contains("解除") || f.contains("催告"))) {
                return true;
            }
        }
        return false;
    }

    private static boolean hasCheck(List<PendingCheck> items, String checkId) {
        if (items == null) {
            return false;
        }
        for (PendingCheck item : items) {
            if (item != null && checkId.equals(item.getCheckId())) {
                return true;
            }
        }
        return false;
    }

    private static PendingCheck findSameTopic(List<PendingCheck> items, String key, String action) {
        if (items == null) {
            return null;
        }
        String topic = normalizeTopic(key);
        for (PendingCheck item : items) {
            if (item == null) {
                continue;
            }
            if (topic.equalsIgnoreCase(item.getSemanticTopic())) {
                return item;
            }
            if (item.getCheckId() != null && item.getCheckId().contains(key)) {
                return item;
            }
            if (StringUtils.hasText(item.getMessage()) && item.getMessage().contains(action)) {
                return item;
            }
        }
        return null;
    }

    private static String normalizeTopic(String key) {
        return key == null ? "GENERAL" : key.replaceAll("\\s+", "_").toUpperCase(Locale.ROOT);
    }

    private static String join(List<String> facts) {
        if (facts == null || facts.isEmpty()) {
            return "";
        }
        return String.join(" ", facts);
    }
}
