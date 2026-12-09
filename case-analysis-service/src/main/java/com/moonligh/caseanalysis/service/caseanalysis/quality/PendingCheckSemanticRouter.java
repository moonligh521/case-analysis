package com.moonligh.caseanalysis.service.caseanalysis.quality;

import com.moonligh.caseanalysis.domain.caseanalysis.model.PendingCheck;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

/**
 * 将模型 pending 候选路由到已有确定性缺口，或判为真正新增的 AI 候选。
 */
@Slf4j
@Component
public class PendingCheckSemanticRouter {

    private static final double JACCARD_SUPPRESS_THRESHOLD = 0.60;
    private static final int MAX_AI_CANDIDATES = 2;
    private static final Pattern NON_TOKEN = Pattern.compile("[^\\p{IsHan}A-Za-z0-9%]+");

    private final P03CandidateAdmissionPolicy candidateAdmissionPolicy;

    public PendingCheckSemanticRouter() {
        this(new P03CandidateAdmissionPolicy());
    }

    @Autowired
    public PendingCheckSemanticRouter(P03CandidateAdmissionPolicy candidateAdmissionPolicy) {
        this.candidateAdmissionPolicy = candidateAdmissionPolicy == null
                ? new P03CandidateAdmissionPolicy() : candidateAdmissionPolicy;
    }

    public record RouteResult(
            List<PendingCheck> mergedDeterministic,
            List<PendingCheck> novelAiCandidates,
            List<String> suppressedTexts) {}

    /** 兼容旧调用：无上下文时仍走主题匹配 + Jaccard。 */
    public RouteResult route(
            List<PendingCheck> deterministic,
            List<String> modelPendingTexts,
            List<EvidenceFact> ledgerFacts) {
        return route(deterministic, modelPendingTexts, ledgerFacts, P03CandidateContext.empty());
    }

    public RouteResult route(
            List<PendingCheck> deterministic,
            List<String> modelPendingTexts,
            List<EvidenceFact> ledgerFacts,
            P03CandidateContext context) {
        List<PendingCheck> mergedDet = copyDeterministic(deterministic);
        Map<String, PendingCheck> byId = new LinkedHashMap<>();
        for (PendingCheck item : mergedDet) {
            if (item != null && StringUtils.hasText(item.getCheckId())) {
                byId.put(item.getCheckId(), item);
                ensureSemanticTopic(item);
            }
        }

        List<String> suppressed = new ArrayList<>();
        List<PendingCheck> novel = new ArrayList<>();
        if (modelPendingTexts == null) {
            return new RouteResult(mergedDet, novel, suppressed);
        }

        P03CandidateContext ctx = context == null
                ? new P03CandidateContext(null, List.of(), ledgerFacts, mergedDet, null, null, null, null)
                : new P03CandidateContext(
                        context.syncSummary(),
                        context.displayedFacts(),
                        ledgerFacts != null ? ledgerFacts : context.ledgerFacts(),
                        mergedDet,
                        context.court(),
                        context.judge(),
                        context.caseNo(),
                        context.causeOfAction());

        boolean usePolicy = candidateAdmissionPolicy.isEnabled();

        for (String raw : modelPendingTexts) {
            if (!StringUtils.hasText(raw)) {
                continue;
            }
            String text = stripDisplayNoise(raw);

            if (usePolicy) {
                P03CandidateAdmission admission = candidateAdmissionPolicy.assess(text, ctx);
                if (admission.decision() == P03CandidateAdmission.Decision.DROP) {
                    suppressed.add(text);
                    continue;
                }
                if (admission.decision() == P03CandidateAdmission.Decision.MERGE_DETERMINISTIC) {
                    String targetId = admission.targetCheckId();
                    if (targetId != null && byId.containsKey(targetId)) {
                        PendingCheck target = byId.get(targetId);
                        appendCandidateText(target, admission.normalizedText());
                        target.setAdmissionReason(admission.reason());
                        if (admission.topic() != null) {
                            target.setEvidenceTopic(admission.topic().name());
                        }
                        PendingCheckMetrics.recordSemanticMerge(targetId);
                    }
                    suppressed.add(text);
                    continue;
                }
                // ADMIT → 继续 Jaccard/限额
                text = admission.normalizedText();
            } else {
                String targetId = matchDeterministicTopic(text);
                if (targetId != null && byId.containsKey(targetId)) {
                    PendingCheck target = byId.get(targetId);
                    appendCandidateText(target, text);
                    PendingCheckMetrics.recordSemanticMerge(targetId);
                    suppressed.add(text);
                    continue;
                }
            }

            if (isSimilarToAnyDeterministic(text, mergedDet)) {
                PendingCheckMetrics.recordAiCandidateSuppressed("jaccard_deterministic");
                suppressed.add(text);
                continue;
            }
            if (isSimilarToLedger(text, ledgerFacts)) {
                PendingCheckMetrics.recordAiCandidateSuppressed("ledger_overlap");
                suppressed.add(text);
                continue;
            }
            PendingCheck candidate = PendingCheckFactory.aiCandidate(text);
            candidate.getCandidateTexts().add(text);
            candidate.setGenerationSource("AI_ADMISSION");
            novel.add(candidate);
        }

        novel = rankAndLimitAi(novel, suppressed);
        PendingCheckMetrics.recordAiCandidateTotal(novel.size());
        if (!suppressed.isEmpty()) {
            log.info("P03 semantic router suppressed={} novelAi={}", suppressed.size(), novel.size());
        }
        return new RouteResult(new ArrayList<>(byId.values()), novel, suppressed);
    }

    private static List<PendingCheck> copyDeterministic(List<PendingCheck> deterministic) {
        if (deterministic == null || deterministic.isEmpty()) {
            return new ArrayList<>();
        }
        return PendingCheckMerger.merge(deterministic);
    }

    static String matchDeterministicTopic(String text) {
        String n = normalize(text);
        if (!StringUtils.hasText(n)) {
            return null;
        }
        if (containsAll(n, "项目方")
                && ((n.contains("97") || n.contains("百分之九十七"))
                        || ((n.contains("回款") || n.contains("支付") || n.contains("付款"))
                                && (n.contains("凭证") || n.contains("回款") || n.contains("支付"))))
                && (n.contains("支付") || n.contains("回款") || n.contains("凭证") || n.contains("付款"))) {
            return PendingCheckIds.PROJECT_PAYMENT_97;
        }
        if (n.contains("关联项目") || n.contains("总包验收") || (n.contains("本合同") && n.contains("关联"))) {
            return PendingCheckIds.ACCEPTANCE_MATERIAL_RELATION;
        }
        if (n.contains("终验") || n.contains("竣工验收合格") || n.contains("终验报告") || n.contains("竣工验收")) {
            return PendingCheckIds.FINAL_ACCEPTANCE_REPORT;
        }
        if (n.contains("整改") || n.contains("复验") || n.contains("质量异议")
                || n.contains("质保起算") || n.contains("质保届满") || n.contains("质保期")) {
            return PendingCheckIds.RECTIFICATION_AND_QUALITY;
        }
        if (n.contains("发票") && (n.contains("开具") || n.contains("送达") || n.contains("签收"))) {
            return PendingCheckIds.INVOICE_AND_DELIVERY;
        }
        if ((n.contains("已付款") || n.contains("银行流水") || n.contains("流水") || n.contains("核销") || n.contains("付款期次"))
                && (n.contains("流水") || n.contains("核销") || n.contains("已付") || n.contains("付款"))) {
            return PendingCheckIds.PAID_AMOUNT_FLOW;
        }
        return null;
    }

    private static boolean isSimilarToAnyDeterministic(String text, List<PendingCheck> deterministic) {
        Set<String> tokens = tokens(text);
        if (tokens.isEmpty()) {
            return false;
        }
        for (PendingCheck item : deterministic) {
            if (item == null) {
                continue;
            }
            double score = jaccard(tokens, tokens(item.getMessage()));
            if (score >= JACCARD_SUPPRESS_THRESHOLD) {
                return true;
            }
            if (item.getCandidateTexts() != null) {
                for (String c : item.getCandidateTexts()) {
                    if (jaccard(tokens, tokens(c)) >= JACCARD_SUPPRESS_THRESHOLD) {
                        return true;
                    }
                }
            }
        }
        return false;
    }

    private static boolean isSimilarToLedger(String text, List<EvidenceFact> ledgerFacts) {
        if (ledgerFacts == null || ledgerFacts.isEmpty()) {
            return false;
        }
        Set<String> tokens = tokens(text);
        for (EvidenceFact fact : ledgerFacts) {
            if (fact == null || !StringUtils.hasText(fact.text())) {
                continue;
            }
            if (jaccard(tokens, tokens(fact.text())) >= JACCARD_SUPPRESS_THRESHOLD) {
                return true;
            }
        }
        return false;
    }

    private static List<PendingCheck> rankAndLimitAi(List<PendingCheck> novel, List<String> suppressed) {
        if (novel.size() <= MAX_AI_CANDIDATES) {
            return novel;
        }
        novel.sort((a, b) -> Integer.compare(scoreAi(b), scoreAi(a)));
        List<PendingCheck> kept = new ArrayList<>(novel.subList(0, MAX_AI_CANDIDATES));
        for (int i = MAX_AI_CANDIDATES; i < novel.size(); i++) {
            PendingCheck dropped = novel.get(i);
            suppressed.add(dropped.getMessage());
            PendingCheckMetrics.recordAiCandidateSuppressed("ai_limit");
        }
        return kept;
    }

    private static int scoreAi(PendingCheck item) {
        int score = 0;
        String msg = item.getMessage() == null ? "" : item.getMessage();
        if (msg.contains("付款") || msg.contains("到期") || msg.contains("条件成就")) {
            score += 4;
        }
        if (msg.contains("补") || msg.contains("提供") || msg.contains("材料") || msg.contains("凭证")) {
            score += 3;
        }
        if (item.getAnchors() != null && !item.getAnchors().isEmpty()) {
            score += 3;
        }
        score += Math.min(msg.length() / 20, 3);
        return score;
    }

    private static void appendCandidateText(PendingCheck target, String text) {
        if (target.getCandidateTexts() == null) {
            target.setCandidateTexts(new ArrayList<>());
        }
        if (!target.getCandidateTexts().contains(text)) {
            target.getCandidateTexts().add(text);
        }
    }

    private static void ensureSemanticTopic(PendingCheck item) {
        if (StringUtils.hasText(item.getSemanticTopic())) {
            return;
        }
        String id = item.getCheckId();
        if (PendingCheckIds.PROJECT_PAYMENT_97.equals(id)) {
            item.setSemanticTopic("PAYMENT_PROJECT_97");
        } else if (PendingCheckIds.FINAL_ACCEPTANCE_REPORT.equals(id)) {
            item.setSemanticTopic("FINAL_ACCEPTANCE");
        } else if (PendingCheckIds.RECTIFICATION_AND_QUALITY.equals(id)) {
            item.setSemanticTopic("RECTIFICATION_QUALITY");
        } else if (PendingCheckIds.ACCEPTANCE_MATERIAL_RELATION.equals(id)) {
            item.setSemanticTopic("ACCEPTANCE_RELATION");
        } else if (PendingCheckIds.INVOICE_AND_DELIVERY.equals(id)) {
            item.setSemanticTopic("INVOICE_DELIVERY");
        } else if (PendingCheckIds.PAID_AMOUNT_FLOW.equals(id)) {
            item.setSemanticTopic("PAID_AMOUNT_FLOW");
        }
    }

    static String normalize(String text) {
        if (text == null) {
            return "";
        }
        return text.trim()
                .replaceAll("\\s+", "")
                .toLowerCase(Locale.ROOT);
    }

    static Set<String> tokens(String text) {
        String n = normalize(text);
        if (!StringUtils.hasText(n)) {
            return Set.of();
        }
        String[] parts = NON_TOKEN.split(n);
        LinkedHashSet<String> out = new LinkedHashSet<>();
        for (String p : parts) {
            if (p.length() >= 2) {
                out.add(p);
            }
        }
        for (int i = 0; i + 1 < n.length(); i++) {
            char a = n.charAt(i);
            char b = n.charAt(i + 1);
            if (Character.UnicodeScript.of(a) == Character.UnicodeScript.HAN
                    && Character.UnicodeScript.of(b) == Character.UnicodeScript.HAN) {
                out.add("" + a + b);
            }
        }
        return out;
    }

    static double jaccard(Set<String> a, Set<String> b) {
        if (a == null || b == null || a.isEmpty() || b.isEmpty()) {
            return 0;
        }
        int inter = 0;
        for (String t : a) {
            if (b.contains(t)) {
                inter++;
            }
        }
        int union = a.size() + b.size() - inter;
        return union == 0 ? 0 : (double) inter / union;
    }

    private static boolean containsAll(String text, String... parts) {
        for (String p : parts) {
            if (!text.contains(p.toLowerCase(Locale.ROOT))) {
                return false;
            }
        }
        return true;
    }

    private static String stripDisplayNoise(String raw) {
        String t = raw.trim();
        t = t.replaceFirst("^\\[(?:AI归纳，待核|AI分析|待补证|AI归纳|冲突待核|待核)\\]\\s*(?:\\[[Pp][0-2]\\]\\s*)?", "");
        return t.trim();
    }
}
