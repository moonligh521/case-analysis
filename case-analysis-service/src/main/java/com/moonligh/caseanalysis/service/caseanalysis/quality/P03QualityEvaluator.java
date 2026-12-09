package com.moonligh.caseanalysis.service.caseanalysis.quality;

import com.moonligh.caseanalysis.domain.caseanalysis.enums.CriticalDefectCode;
import com.moonligh.caseanalysis.domain.caseanalysis.model.ContractPaymentPhase;
import com.moonligh.caseanalysis.domain.caseanalysis.model.CriticalDefect;
import com.moonligh.caseanalysis.domain.caseanalysis.model.NodeQualityContext;
import com.moonligh.caseanalysis.domain.caseanalysis.model.NodeQualityReport;
import com.moonligh.caseanalysis.domain.caseanalysis.model.PendingCheck;
import com.moonligh.caseanalysis.domain.caseanalysis.model.QualityDimensionScore;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

/**
 * P03 梳理质量：主体纯度 30 / 付款条件诚实 25 / 来源覆盖 20 / 违约事实 15 / 非降级 10。
 * {@code DEGRADED} 硬封顶 84，不可自动视为通过。
 */
@Component
public class P03QualityEvaluator implements NodeQualityEvaluator {

    private static final int DEGRADED_CAP = 84;

    @Override
    public String nodeCode() {
        return "P03";
    }

    @Override
    public NodeQualityReport evaluate(NodeQualityContext context) {
        NodeQualityContext ctx = context == null ? NodeQualityContext.builder().build() : context;
        List<CriticalDefect> defects = new ArrayList<>();

        int party = scorePartyPurity(ctx, defects);
        int payment = scorePaymentHonesty(ctx, defects);
        int source = scoreSourceCoverage(ctx, defects);
        int breach = scoreBreachPresence(ctx, defects);
        int nonDegraded = ctx.isDegraded() ? 0 : 10;

        boolean incompleteFacts = StringUtils.hasText(ctx.getFactCompleteness())
                && !"COMPLETE".equalsIgnoreCase(ctx.getFactCompleteness().trim());
        boolean missingCritical = ctx.getMissingFactKeys() != null
                && ctx.getMissingFactKeys().stream().anyMatch(k ->
                        k != null && (k.equalsIgnoreCase("BREACH")
                                || k.toUpperCase(Locale.ROOT).contains("PAYMENT")
                                || k.toUpperCase(Locale.ROOT).contains("PARTY")));
        if (!ctx.isCanRunDownstream() && (incompleteFacts || missingCritical || ctx.getPartyDefectCount() > 0)) {
            source = Math.min(source, 15);
        }

        List<QualityDimensionScore> dims = List.of(
                NodeQualityReports.dim("PARTY_PURITY", 30, party, "主体白名单纯度"),
                NodeQualityReports.dim("PAYMENT_CONDITION_HONESTY", 25, payment, "付款条件状态诚实"),
                NodeQualityReports.dim("SOURCE_COVERAGE", 20, source, "事实来源锚点"),
                NodeQualityReports.dim("BREACH_PRESENCE", 15, breach, "违约/待核 BREACH 事实"),
                NodeQualityReports.dim("NON_DEGRADED", 10, nonDegraded, "非 DEGRADED 路径"));

        int raw = party + payment + source + breach + nonDegraded;
        Integer cap = null;
        String kind = "DIAGNOSTIC";
        boolean hardRedline = ctx.isDegraded() || ctx.isPartyPollution() || ctx.getPartyDefectCount() > 0;
        boolean admissibleRisk = ctx.isCanRunDownstream();
        if (hardRedline || (!admissibleRisk && (incompleteFacts || missingCritical))) {
            cap = DEGRADED_CAP;
        }
        // 成果分仅在无红线时视为 DELIVERY；有红线时保留诊断分但 disposition=FAILED_REDLINE
        if (cap == null) {
            kind = "DELIVERY";
        }
        return NodeQualityReports.finalize(nodeCode(), raw, cap, kind, dims, defects, ctx);
    }

    private static int scorePartyPurity(NodeQualityContext ctx, List<CriticalDefect> defects) {
        if (ctx.isPartyPollution()) {
            defects.add(CriticalDefect.builder()
                    .code(CriticalDefectCode.PARTY_POLLUTION)
                    .severity("CRITICAL")
                    .fieldPath("parties")
                    .message("主体列表存在正文碎片污染")
                    .sourceRefs(List.of())
                    .reRunHint("经签约页/盖章页/用户确认后再写入当事人")
                    .build());
            return 0;
        }
        boolean anyParty = (ctx.getPlaintiffs() != null && !ctx.getPlaintiffs().isEmpty())
                || (ctx.getDefendants() != null && !ctx.getDefendants().isEmpty());
        return anyParty ? 30 : 24;
    }

    private static int scorePaymentHonesty(NodeQualityContext ctx, List<CriticalDefect> defects) {
        if (ctx.isPaymentConditionOverstated()) {
            defects.add(CriticalDefect.builder()
                    .code(CriticalDefectCode.PAYMENT_CONDITION_OVERSTATED)
                    .severity("CRITICAL")
                    .fieldPath("paymentPhases.conditionStatus")
                    .message("付款条件被高估为已证实")
                    .sourceRefs(List.of())
                    .reRunHint("仅由 PaymentConditionStateMachine 写入 CONDITION_PROVEN")
                    .build());
            return 0;
        }
        List<ContractPaymentPhase> phases =
                ctx.getPaymentPhases() == null ? List.of() : ctx.getPaymentPhases();
        if (phases.isEmpty()) {
            return 20;
        }
        return 25;
    }

    private static int scoreSourceCoverage(NodeQualityContext ctx, List<CriticalDefect> defects) {
        List<NodeQualityContext.OrganizeFactHook> facts =
                ctx.getFacts() == null ? List.of() : ctx.getFacts();
        if (facts.isEmpty()) {
            return 16;
        }
        int withSource = 0;
        for (NodeQualityContext.OrganizeFactHook f : facts) {
            if (f != null && f.getSourceIds() != null && !f.getSourceIds().isEmpty()) {
                withSource++;
            }
        }
        if (withSource < facts.size()) {
            defects.add(CriticalDefect.builder()
                    .code(CriticalDefectCode.FACT_SOURCE_MISSING)
                    .severity("CRITICAL")
                    .fieldPath("facts.sources")
                    .message("存在缺少来源锚点的梳理事实")
                    .sourceRefs(List.of())
                    .reRunHint("为事实补齐 sourceIds/页码后再进入 P04")
                    .build());
            return (int) Math.round(20.0 * withSource / facts.size());
        }
        return 20;
    }

    private static int scoreBreachPresence(NodeQualityContext ctx, List<CriticalDefect> defects) {
        List<ContractPaymentPhase> phases =
                ctx.getPaymentPhases() == null ? List.of() : ctx.getPaymentPhases();
        boolean needsBreachSignal = !phases.isEmpty();
        boolean hasBreach = ctx.isHasBreachFact() || detectBreach(ctx);
        if (needsBreachSignal && !hasBreach) {
            defects.add(CriticalDefect.builder()
                    .code(CriticalDefectCode.FACT_SOURCE_MISSING)
                    .severity("CRITICAL")
                    .fieldPath("BREACH")
                    .message("存在付款期次但缺少 BREACH 待核/违约事实")
                    .sourceRefs(List.of())
                    .reRunHint("由 BreachFactEnsurer 生成待核 BREACH 事实")
                    .build());
            return 0;
        }
        return hasBreach || !needsBreachSignal ? 15 : 0;
    }

    private static boolean detectBreach(NodeQualityContext ctx) {
        if (ctx.getPendingChecks() != null) {
            for (PendingCheck check : ctx.getPendingChecks()) {
                if (check == null) {
                    continue;
                }
                if (containsBreachToken(check.getCategory())
                        || containsBreachToken(check.getEvidenceTopic())
                        || containsBreachToken(check.getSemanticTopic())
                        || containsBreachToken(check.getMessage())) {
                    return true;
                }
            }
        }
        if (ctx.getFacts() != null) {
            for (NodeQualityContext.OrganizeFactHook f : ctx.getFacts()) {
                if (f == null) {
                    continue;
                }
                if (containsBreachToken(f.getFactType()) || containsBreachToken(f.getText())) {
                    return true;
                }
            }
        }
        return false;
    }

    private static boolean containsBreachToken(String raw) {
        if (!StringUtils.hasText(raw)) {
            return false;
        }
        String s = raw.trim().toUpperCase(Locale.ROOT);
        return s.contains("BREACH") || s.contains("违约");
    }
}
