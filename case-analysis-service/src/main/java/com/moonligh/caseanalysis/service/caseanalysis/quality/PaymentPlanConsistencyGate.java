package com.moonligh.caseanalysis.service.caseanalysis.quality;

import com.moonligh.caseanalysis.domain.caseanalysis.model.CaseDisputeItem;
import com.moonligh.caseanalysis.domain.caseanalysis.model.CaseOrganizeSnapshot;
import com.moonligh.caseanalysis.domain.caseanalysis.model.ContractPaymentPhase;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

/** Prevents P04/P05 from contradicting an already structured P03 payment plan. */
@Component
public class PaymentPlanConsistencyGate {
    private static final String CORRECTION = "合同条款已记载各期付款条件；各期条件的实际成就证据尚待核验。";
    private static final String[] STALE_ASSERTIONS = {
            "分四期的具体金额、比例、触发条件未提供",
            "各期具体金额、比例、触发条件未提供",
            "四期具体金额、比例、触发条件未提供",
            "各期具体金额、比例及付款触发条件未提供",
            "各期具体金额、比例及支付节点未提供",
            "各期付款条款、金额、比例、触发条件未提供",
            "其余期次金额、比例、触发条件未获可确认记载",
            "其余各期金额、比例、触发条件未获记载",
            "其余期次条件不明",
            "明细未载明",
            "付款节点未提供",
            "合同付款条款未提供"
    };
    private static final Pattern STALE_PATTERN = Pattern.compile(
            "(?:分四期|各期|四期|其余期次)的?(?:具体)?(?:金额|比例|触发条件|付款节点|明细|付款条款)"
                    + "[、，和及]*(?:金额|比例|触发条件|付款节点|明细)?[^。；]{0,24}"
                    + "(?:未提供|未载明|未获可确认记载|未获记载|不明)");

    public record Projection(boolean applied, int staleAssertionCount, int phaseCount) {}

    private record Rewrite(String value, int hits) {}

    public Projection enforce(List<CaseDisputeItem> disputes, CaseOrganizeSnapshot organize) {
        int phaseCount = organize == null || organize.getPaymentPhases() == null
                ? 0 : (int) organize.getPaymentPhases().stream().filter(java.util.Objects::nonNull).count();
        if (disputes == null || phaseCount < 2) return new Projection(false, 0, phaseCount);
        int stale = 0;
        for (CaseDisputeItem item : disputes) {
            if (item == null) continue;
            Rewrite title = rewriteCount(item.getTitle());
            item.setTitle(title.value());
            Rewrite fact = rewriteCount(item.getFactBasis());
            item.setFactBasis(fact.value());
            Rewrite elab = rewriteCount(item.getElaboration());
            item.setElaboration(elab.value());
            Rewrite query = rewriteCount(item.getRetrievalQuery());
            item.setRetrievalQuery(query.value());
            stale += title.hits() + fact.hits() + elab.hits() + query.hits();
        }
        return new Projection(stale > 0, stale, phaseCount);
    }

    /**
     * P11 PATCH decision after {@link #enforce}. Residual「分四期的具体金额」is only stale
     * when a multi-phase ledger exists; with fewer than two phases that wording can be legitimate.
     */
    public static boolean shouldPatchStaleProjection(Projection projection, List<CaseDisputeItem> disputes) {
        return projection != null
                && projection.phaseCount() >= 2
                && hasResidualFourPhaseMissingAssertion(disputes);
    }

    static boolean hasResidualFourPhaseMissingAssertion(List<CaseDisputeItem> disputes) {
        if (disputes == null) {
            return false;
        }
        for (CaseDisputeItem item : disputes) {
            if (item == null) {
                continue;
            }
            if (containsFourPhaseMissing(item.getTitle())
                    || containsFourPhaseMissing(item.getFactBasis())
                    || containsFourPhaseMissing(item.getElaboration())
                    || containsFourPhaseMissing(item.getRetrievalQuery())) {
                return true;
            }
        }
        return false;
    }

    private static boolean containsFourPhaseMissing(String value) {
        return StringUtils.hasText(value) && value.contains("分四期的具体金额");
    }

    public static List<Map<String, Object>> ledgerSummary(CaseOrganizeSnapshot organize) {
        List<Map<String, Object>> out = new ArrayList<>();
        if (organize == null || organize.getPaymentPhases() == null) return out;
        for (ContractPaymentPhase phase : organize.getPaymentPhases()) {
            if (phase == null) continue;
            Map<String, Object> row = new LinkedHashMap<>();
            row.put("phase", phase.getPhase() == null ? "" : phase.getPhase());
            row.put("ratio", phase.getRatio() == null ? "" : phase.getRatio());
            row.put("amount", phase.getAmount() == null ? "" : phase.getAmount());
            String conditions = phase.getConditions() == null ? "" : phase.getConditions();
            row.put("conditions", conditions.length() <= 260 ? conditions : conditions.substring(0, 260));
            row.put("source", phase.getSource() == null ? "" : phase.getSource());
            row.put("conditionStatus", phase.getConditionStatus() == null ? "" : phase.getConditionStatus());
            out.add(row);
        }
        return out;
    }

    private static Rewrite rewriteCount(String value) {
        if (!StringUtils.hasText(value)) return new Rewrite(value, 0);
        String rewritten = value;
        int hits = 0;
        for (String stale : STALE_ASSERTIONS) {
            int found = 0;
            int from = 0;
            while ((from = rewritten.indexOf(stale, from)) >= 0) {
                found++;
                from += stale.length();
            }
            if (found == 0) continue;
            rewritten = rewritten.replace(stale, CORRECTION);
            hits += found;
        }
        Matcher matcher = STALE_PATTERN.matcher(rewritten);
        StringBuffer buf = new StringBuffer();
        while (matcher.find()) {
            hits++;
            matcher.appendReplacement(buf, Matcher.quoteReplacement(CORRECTION));
        }
        matcher.appendTail(buf);
        return new Rewrite(buf.toString(), hits);
    }
}
