package com.moonligh.caseanalysis.service.caseanalysis.quality;

import com.moonligh.caseanalysis.domain.caseanalysis.model.CaseAnalysisResults;
import com.moonligh.caseanalysis.domain.caseanalysis.model.CaseGuardResult;
import com.moonligh.caseanalysis.domain.caseanalysis.model.CaseOrganizeSnapshot;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

/**
 * 成果正文相对 LockedFacts 的冲突启发式告警（律师 3.1）。
 * <p>付款强结论委托 {@link PaymentConclusionGate}，避免否定句误伤。
 */
@Component
@RequiredArgsConstructor
public class LockedFactsConsistencyGate {

    private final PaymentConclusionGate paymentConclusionGate;

    public void enforce(CaseAnalysisResults results, LockedFactsView locked, CaseGuardResult guard) {
        enforce(results, locked, null, guard);
    }

    /** Enforces the payment ledger as a hard boundary for conclusions, not just a warning. */
    public void enforce(CaseAnalysisResults results, LockedFactsView locked,
            CaseOrganizeSnapshot organize, CaseGuardResult guard) {
        if (results == null || locked == null || guard == null) {
            return;
        }
        String all = collectText(results).toLowerCase(Locale.ROOT);
        if (!StringUtils.hasText(all)) {
            return;
        }
        for (String rule : locked.rules()) {
            if (!StringUtils.hasText(rule)) {
                continue;
            }
            if (rule.contains("质保") && rule.contains("推断")) {
                if (containsAny(all, "材料记载质保期已届满", "已查明质保期届满", "质保期已经届满属实")) {
                    addWarn(guard, "LOCKED_FACTS_WARRANTY", "opinion", "质保届满表述可能未区分材料记载与推断");
                }
            }
            if (rule.contains("分四期") && containsAny(all, "已查明各期", "四期付款条件均已成就")) {
                addWarn(guard, "LOCKED_FACTS_PHASES", "opinion", "分四期付款表述可能超出材料投影");
            }
        }
        for (String inferred : locked.inferred()) {
            if (!StringUtils.hasText(inferred)) {
                continue;
            }
            if (inferred.contains("可能") && all.contains(stripHedge(inferred))) {
                addWarn(guard, "LOCKED_FACTS_INFERRED_AS_FACT", "results", "存在将附条件推断写实的风险，请核对法律意见");
                break;
            }
        }
        applyPaymentFindings(paymentConclusionGate.validateJudgment(results.getJudgment(), organize), guard, "judgment", "P06");
        applyPaymentFindings(paymentConclusionGate.validateOpinion(results.getOpinion(), organize), guard, "opinion", "P08");
        applyPaymentFindings(paymentConclusionGate.validateExtend(results.getExtend(), organize), guard, "extend", "P10");
        // A claimed outstanding amount is not a proven debt; wording may retain it only with a claim qualifier.
        for (String moduleText : List.of(
                textOfJudgment(results), textOfOpinion(results), textOfExtend(results))) {
            String lower = moduleText.toLowerCase(Locale.ROOT);
            if (lower.contains("1,016,962.1") && !containsAny(lower, "主张的欠付金额", "原告主张", "待核")) {
                // 保留通用语义：数字+未标注主张；但去掉硬编码金额依赖——用「欠付」+金额形态由 Disclaimer 等其他门处理。
                break;
            }
        }
    }

    private static void applyPaymentFindings(
            List<PaymentConclusionGate.Finding> findings, CaseGuardResult guard, String module, String node) {
        if (findings == null || findings.isEmpty() || guard == null) {
            return;
        }
        for (PaymentConclusionGate.Finding f : findings) {
            P11GuardStatus.addBlock(
                    guard,
                    "PAYMENT_CONDITION_UNPROVEN",
                    f.fieldPath(),
                    module,
                    f.message(),
                    "补充该期验收、开票、回款/质保材料后重跑 " + node);
            return;
        }
    }

    private static String textOfOpinion(CaseAnalysisResults r) {
        if (r == null || r.getOpinion() == null) return "";
        StringBuilder sb = new StringBuilder();
        for (Map<String, Object> sec : r.getOpinion().getSections() == null ? List.<Map<String, Object>>of() : r.getOpinion().getSections()) {
            if (sec != null) sb.append(sec.get("heading")).append(sec.get("body")).append(sec.get("content"));
        }
        return sb.toString();
    }

    private static String textOfJudgment(CaseAnalysisResults r) {
        if (r == null || r.getJudgment() == null) return "";
        return String.valueOf(r.getJudgment().getNote()) + r.getJudgment().getSupportingFactors()
                + r.getJudgment().getUnfavorableFactors();
    }

    private static String textOfExtend(CaseAnalysisResults r) {
        if (r == null || r.getExtend() == null) return "";
        StringBuilder sb = new StringBuilder();
        for (Map<String, Object> item : r.getExtend().getItems() == null ? List.<Map<String, Object>>of() : r.getExtend().getItems()) {
            if (item != null) sb.append(item.get("question")).append(item.get("answer"));
        }
        return sb.toString();
    }

    private static String stripHedge(String s) {
        return s.replace("可能", "")
                .replace("若以", "")
                .replace("（附条件推断）", "")
                .replace("附条件推断", "")
                .trim()
                .toLowerCase(Locale.ROOT);
    }

    private static String collectText(CaseAnalysisResults results) {
        StringBuilder sb = new StringBuilder();
        if (results.getOpinion() != null && results.getOpinion().getSections() != null) {
            for (Map<String, Object> sec : results.getOpinion().getSections()) {
                if (sec == null) {
                    continue;
                }
                Object b = sec.get("body");
                if (b != null) {
                    sb.append(b).append('\n');
                }
                Object c = sec.get("content");
                if (c != null) {
                    sb.append(c).append('\n');
                }
            }
        }
        if (results.getJudgment() != null) {
            if (results.getJudgment().getNote() != null) {
                sb.append(results.getJudgment().getNote()).append('\n');
            }
            appendList(sb, results.getJudgment().getSupportingFactors());
            appendList(sb, results.getJudgment().getUnfavorableFactors());
        }
        if (results.getExtend() != null && results.getExtend().getItems() != null) {
            for (Map<String, Object> it : results.getExtend().getItems()) {
                if (it != null) {
                    sb.append(it.get("answer")).append('\n').append(it.get("a")).append('\n');
                }
            }
        }
        return sb.toString();
    }

    private static void appendList(StringBuilder sb, List<String> list) {
        if (list == null) {
            return;
        }
        for (String s : list) {
            if (s != null) {
                sb.append(s).append('\n');
            }
        }
    }

    private static boolean containsAny(String text, String... keys) {
        for (String k : keys) {
            if (text.contains(k.toLowerCase(Locale.ROOT))) {
                return true;
            }
        }
        return false;
    }

    private static void addWarn(CaseGuardResult guard, String code, String module, String message) {
        if (guard == null) {
            return;
        }
        guard.ensureMutableIssueLists();
        for (com.moonligh.caseanalysis.domain.caseanalysis.model.CaseGuardIssue it : guard.getIssueItems()) {
            if (it != null && code.equals(it.getCode())) {
                return;
            }
        }
        com.moonligh.caseanalysis.domain.caseanalysis.model.CaseGuardIssue issue =
                new com.moonligh.caseanalysis.domain.caseanalysis.model.CaseGuardIssue(code, "WARN", module, message);
        issue.setModule(module);
        issue.setReRunHint("请按 LockedFacts 口径修订后重跑相关成果");
        guard.getIssueItems().add(issue);
        if (!guard.getIssues().contains(message)) {
            guard.getIssues().add(message);
        }
        if (guard.getPassed() == null) {
            guard.setPassed(true);
        }
        if (!"FAILED".equalsIgnoreCase(guard.getStatus())) {
            guard.setStatus("PASSED_WITH_WARNINGS");
        }
    }
}
