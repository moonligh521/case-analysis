package com.moonligh.caseanalysis.service.caseanalysis.quality;

import com.moonligh.caseanalysis.domain.caseanalysis.enums.PaymentConditionStatus;
import com.moonligh.caseanalysis.domain.caseanalysis.model.CaseAnalysisResults;
import com.moonligh.caseanalysis.domain.caseanalysis.model.CaseOrganizeSnapshot;
import com.moonligh.caseanalysis.domain.caseanalysis.model.ContractPaymentPhase;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Pattern;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

/**
 * 付款强结论门禁：UNPROVEN/CONFLICTED 期次不得输出肯定性「已到期/应支付」等表述。
 * <p>否定句（不得认定 / 暂不能确认 / 不认定）中的「已到期」不算强结论。
 */
@Component
public class PaymentConclusionGate {

    private static final Pattern NEGATION_NEAR_DUE = Pattern.compile(
            "(不得认定|不得推定|不能确认|暂不能|不认定|尚未|未证明|禁止写成|不得写为|不写为).{0,16}(已到期|当然到期|应支付|应当支付|当然支持)");

    private static final String[] GLOBAL_STRONG = {
            "付款条件均已成就", "各期均已到期", "应全额支持", "当然到期", "应当支付", "当然支持"
    };

    private static final String[] PHASE_STRONG = {
            "该期已到期", "该期条件已成就", "该期应予支持", "应支付", "已逾期", "已到期", "应当支付", "当然支持"
    };

    public record Finding(String phase, String fieldPath, String message) {}

    public List<Finding> validate(String module, String text, CaseOrganizeSnapshot organize) {
        List<Finding> out = new ArrayList<>();
        if (organize == null || organize.getPaymentPhases() == null || organize.getPaymentPhases().isEmpty()) {
            return out;
        }
        String all = text == null ? "" : text.toLowerCase(Locale.ROOT);
        if (!StringUtils.hasText(all)) {
            return out;
        }
        String stripped = stripNegations(all);
        boolean assertedAsDue = containsAny(stripped, GLOBAL_STRONG);
        for (ContractPaymentPhase phase : organize.getPaymentPhases()) {
            if (phase == null || !isUnprovenOrConflicted(phase)) {
                continue;
            }
            String phaseNo = phase.getPhase() == null ? "" : phase.getPhase().trim();
            String marker = phaseNo.toLowerCase(Locale.ROOT);
            boolean phaseHit = StringUtils.hasText(marker)
                    && stripped.contains(marker)
                    && containsAny(stripped, PHASE_STRONG);
            if (assertedAsDue || phaseHit) {
                out.add(new Finding(
                        phaseNo,
                        "paymentPhases." + (StringUtils.hasText(phaseNo) ? phaseNo : "?"),
                        "付款期 " + phaseNo + " 的触发条件尚未证明，成果不得写为已到期或当然支持"));
            }
        }
        return out;
    }

    public List<Finding> validateOpinion(CaseAnalysisResults.OpinionBlock block, CaseOrganizeSnapshot organize) {
        return validate("opinion", textOfOpinion(block), organize);
    }

    public List<Finding> validateExtend(CaseAnalysisResults.ExtendBlock block, CaseOrganizeSnapshot organize) {
        return validate("extend", textOfExtend(block), organize);
    }

    public List<Finding> validateJudgment(CaseAnalysisResults.JudgmentBlock block, CaseOrganizeSnapshot organize) {
        return validate("judgment", textOfJudgment(block), organize);
    }

    private static boolean isUnprovenOrConflicted(ContractPaymentPhase phase) {
        PaymentConditionStatus st = phase.conditionStatusEnum();
        if (st == PaymentConditionStatus.UNPROVEN || st == PaymentConditionStatus.CONFLICTED) {
            return true;
        }
        String raw = phase.getConditionStatus();
        return raw != null
                && ("UNPROVEN".equalsIgnoreCase(raw.trim()) || "CONFLICTED".equalsIgnoreCase(raw.trim()));
    }

    /** 去掉否定语境片段，避免「暂不能确认…已到期」误伤。 */
    public static String stripNegations(String text) {
        if (!StringUtils.hasText(text)) {
            return "";
        }
        return NEGATION_NEAR_DUE.matcher(text).replaceAll(" ");
    }

    private static boolean containsAny(String text, String... keys) {
        for (String k : keys) {
            if (text.contains(k.toLowerCase(Locale.ROOT))) {
                return true;
            }
        }
        return false;
    }

    private static String textOfOpinion(CaseAnalysisResults.OpinionBlock block) {
        if (block == null || block.getSections() == null) {
            return "";
        }
        StringBuilder sb = new StringBuilder();
        for (Map<String, Object> sec : block.getSections()) {
            if (sec == null) {
                continue;
            }
            sb.append(sec.get("heading")).append(sec.get("body")).append(sec.get("content"));
        }
        return sb.toString();
    }

    private static String textOfExtend(CaseAnalysisResults.ExtendBlock block) {
        if (block == null || block.getItems() == null) {
            return "";
        }
        StringBuilder sb = new StringBuilder();
        for (Map<String, Object> item : block.getItems()) {
            if (item == null) {
                continue;
            }
            sb.append(item.get("question")).append(item.get("answer")).append(item.get("a"));
        }
        if (block.getQuestions() != null) {
            block.getQuestions().forEach(sb::append);
        }
        return sb.toString();
    }

    private static String textOfJudgment(CaseAnalysisResults.JudgmentBlock block) {
        if (block == null) {
            return "";
        }
        return String.valueOf(block.getNote())
                + block.getSupportingFactors()
                + block.getUnfavorableFactors();
    }
}
