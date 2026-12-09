package com.moonligh.caseanalysis.service.caseanalysis.quality;

import com.moonligh.caseanalysis.domain.caseanalysis.model.CaseOrganizeSnapshot;
import com.moonligh.caseanalysis.domain.caseanalysis.model.CaseSyncSnapshot;
import com.moonligh.caseanalysis.domain.caseanalysis.model.ContractPaymentPhase;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.springframework.util.StringUtils;

/**
 * 将同步阶段已识别的合同付款事实回填到 P03。
 * 材料账本期次是权威主键；模型只能按条款号补全，不能合并相同比例的两期。
 */
public final class ContractPaymentPlanReconciler {

    private ContractPaymentPlanReconciler() {}

    public static boolean reconcile(CaseSyncSnapshot sync, CaseOrganizeSnapshot organize) {
        if (organize == null) {
            return false;
        }
        List<ContractPaymentPhase> extracted = extract(sync);
        if (extracted.isEmpty()) {
            return hasPhases(organize);
        }
        Map<String, ContractPaymentPhase> evidence = new LinkedHashMap<>();
        for (ContractPaymentPhase phase : extracted) {
            if (phase == null || !StringUtils.hasText(phase.getPhase())) {
                continue;
            }
            String key = canonicalPhaseKey(phase.getPhase(), List.of());
            ContractPaymentPhase current = evidence.get(key);
            if (current == null) {
                phase.setPhase(key);
                evidence.put(key, phase);
            } else {
                PaymentPhaseLedger.fillBlank(current, phase);
            }
        }
        Map<String, ContractPaymentPhase> merged = new LinkedHashMap<>(evidence);
        if (organize.getPaymentPhases() != null) {
            List<String> evidenceKeys = new ArrayList<>(evidence.keySet());
            for (ContractPaymentPhase phase : organize.getPaymentPhases()) {
                if (phase == null || !StringUtils.hasText(phase.getPhase())) {
                    continue;
                }
                String key = canonicalPhaseKey(phase.getPhase(), evidenceKeys);
                ContractPaymentPhase current = merged.get(key);
                if (current != null) {
                    PaymentPhaseLedger.fillBlank(current, phase);
                    overlayAssessment(current, phase);
                } else if (evidence.isEmpty()) {
                    phase.setPhase(key);
                    merged.put(key, phase);
                }
            }
        }
        organize.setPaymentPhases(new ArrayList<>(merged.values()));
        return true;
    }

    /** P03 基于全案形成的逐期评估优先于材料抽取阶段的保守默认值。 */
    private static void overlayAssessment(ContractPaymentPhase target, ContractPaymentPhase assessed) {
        if (StringUtils.hasText(assessed.getConditionStatus())) {
            target.setConditionStatus(assessed.getConditionStatus());
        }
        if (StringUtils.hasText(assessed.getClaimStatus())) {
            target.setClaimStatus(assessed.getClaimStatus());
        }
        if (StringUtils.hasText(assessed.getDispute())) {
            target.setDispute(assessed.getDispute());
        }
    }

    /** 将“第1期/一期/付款期次3.1”统一为合同条款号；已有 3.x 计划时按顺序映射。 */
    private static String canonicalPhaseKey(String raw, List<String> evidenceKeys) {
        String clause = PaymentPhaseLedger.clauseNo(raw);
        if (StringUtils.hasText(clause) && clause.matches("[0-9]+\\.[0-9]+")) {
            return clause;
        }
        String value = raw == null ? "" : raw.replaceAll("\\s+", "").trim();
        Matcher clauseDigits = Pattern.compile("([0-9]+\\.[0-9]+)").matcher(value);
        if (clauseDigits.find()) {
            return clauseDigits.group(1);
        }
        Matcher ordinal = Pattern.compile("(?:第)?([一二三四五六七八九十]|[0-9]+)(?:期)?").matcher(value);
        if (ordinal.find()) {
            int n = chineseNumber(ordinal.group(1));
            if (n > 0 && evidenceKeys != null && n <= evidenceKeys.size()) {
                return evidenceKeys.get(n - 1);
            }
            return "第" + ordinal.group(1) + "期";
        }
        return value;
    }

    private static int chineseNumber(String value) {
        if (value == null) {
            return -1;
        }
        if (value.matches("[0-9]+")) {
            return Integer.parseInt(value);
        }
        return "一二三四五六七八九十".indexOf(value) + 1;
    }

    static List<ContractPaymentPhase> extract(CaseSyncSnapshot sync) {
        return PaymentPhaseLedger.from(sync).phases();
    }

    private static boolean hasPhases(CaseOrganizeSnapshot organize) {
        return organize != null && organize.getPaymentPhases() != null && !organize.getPaymentPhases().isEmpty();
    }
}
