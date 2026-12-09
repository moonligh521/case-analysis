package com.moonligh.caseanalysis.service.caseanalysis.quality;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.moonligh.caseanalysis.domain.caseanalysis.model.CaseOrganizeSnapshot;
import com.moonligh.caseanalysis.domain.caseanalysis.model.CaseSyncSnapshot;
import com.moonligh.caseanalysis.domain.caseanalysis.model.ContractPaymentPhase;
import com.moonligh.caseanalysis.domain.caseanalysis.model.PendingCheck;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

@Component
public class P03SnapshotComposer {

    private static final List<String> FINAL_ACCEPTANCE_DOUBT_MARKERS = List.of(
            "尚无", "未有", "未提供", "未提交", "未能", "不能认定", "无法认定", "待核", "待补", "无证明", "缺少",
            "未载明", "不能单独证明");

    private static final List<String> AFFIRMATIVE_ACCEPTANCE_MARKERS = List.of(
            "终验合格", "验收合格", "验收完成", "验收已完成", "履行完毕", "竣工验收合格");

    private static final Pattern BRACKET_PREFIX = Pattern.compile("^\\[[^\\]]+\\]\\s*");

    private final ObjectMapper objectMapper;
    private final PendingCheckSemanticRouter pendingCheckSemanticRouter;
    private final ClaimSourceValidator claimSourceValidator;
    private final P03CandidateAdmissionPolicy candidateAdmissionPolicy;

    /** 测试兼容构造。 */
    public P03SnapshotComposer(ObjectMapper objectMapper) {
        this(objectMapper, new PendingCheckSemanticRouter(), new ClaimSourceValidator(),
                new P03CandidateAdmissionPolicy());
    }

    @Autowired
    public P03SnapshotComposer(
            ObjectMapper objectMapper,
            PendingCheckSemanticRouter pendingCheckSemanticRouter,
            ClaimSourceValidator claimSourceValidator,
            P03CandidateAdmissionPolicy candidateAdmissionPolicy) {
        this.objectMapper = objectMapper;
        this.pendingCheckSemanticRouter =
                pendingCheckSemanticRouter == null ? new PendingCheckSemanticRouter() : pendingCheckSemanticRouter;
        this.claimSourceValidator =
                claimSourceValidator == null ? new ClaimSourceValidator() : claimSourceValidator;
        this.candidateAdmissionPolicy = candidateAdmissionPolicy == null
                ? new P03CandidateAdmissionPolicy() : candidateAdmissionPolicy;
    }

    record FactMergeResult(
            List<String> facts,
            List<String> modelPendingCandidates,
            Map<String, List<String>> candidateTextsByCheckId) {}

    record ModelFactRouting(
            List<String> pendingCandidates,
            Map<String, List<String>> candidateTextsByCheckId) {}

    public CaseOrganizeSnapshot compose(
            CaseSyncSnapshot sync, P03EvidenceLedger ledger, CaseOrganizeSnapshot narrative) {
        CaseOrganizeSnapshot out = narrative == null ? new CaseOrganizeSnapshot() : deepCopyNarrative(narrative);
        out.setPlaintiffs(selectParties(sync, out.getPlaintiffs()));
        out.setDefendants(selectParties(sync, out.getDefendants()));
        List<PendingCheck> deterministic = ledger.deterministicPendingCheckItems();
        FactMergeResult merged = mergeFacts(sync, ledger.confirmedFacts(), out.getFacts(), deterministic);
        out.setFacts(merged.facts());
        ClaimSourceValidator.ClaimValidationResult claimResult = claimSourceValidator.validateStrings(
                out.getClaims(), sync == null ? null : sync.getSummary(), null);
        out.setClaims(claimResult.claims());
        out.setSuggestedClaims(claimResult.suggestedClaims());
        List<PendingCheck> deterministicWithMerged = mergeCandidateTexts(
                deterministic, merged.candidateTextsByCheckId());
        List<String> rawModelCandidates = concatPending(out.getPendingChecks(), merged.modelPendingCandidates());
        P03CandidateContext routeContext = new P03CandidateContext(
                sync == null ? null : sync.getSummary(),
                merged.facts(),
                ledger.confirmedFacts(),
                deterministicWithMerged,
                sync == null ? null : sync.getCourt(),
                sync == null ? null : sync.getJudge(),
                null,
                sync == null ? null : sync.getAnalysisFocus());
        PendingCheckSemanticRouter.RouteResult routed = pendingCheckSemanticRouter.route(
                deterministicWithMerged, rawModelCandidates, ledger.confirmedFacts(), routeContext);
        out.setPendingCheckItems(PendingCheckMerger.merge(
                routed.mergedDeterministic(), routed.novelAiCandidates()));
        PendingCheckLimiter.limitForDisplayAndDownstream(out);
        PendingCheckMerger.normalizeSnapshot(out);
        out.setPaymentPhases(deepCopyPhases(ledger.paymentPhases()));
        if (!StringUtils.hasText(out.getCauseOfAction()) && narrative != null) {
            out.setCauseOfAction(narrative.getCauseOfAction());
        }
        return out;
    }

    private static List<PendingCheck> mergeCandidateTexts(
            List<PendingCheck> deterministic, Map<String, List<String>> byCheckId) {
        List<PendingCheck> base = PendingCheckMerger.merge(deterministic == null ? List.of() : deterministic);
        if (byCheckId == null || byCheckId.isEmpty()) {
            return base;
        }
        for (PendingCheck item : base) {
            if (item == null || !StringUtils.hasText(item.getCheckId())) {
                continue;
            }
            List<String> extras = byCheckId.get(item.getCheckId());
            if (extras == null || extras.isEmpty()) {
                continue;
            }
            if (item.getCandidateTexts() == null) {
                item.setCandidateTexts(new ArrayList<>());
            }
            for (String text : extras) {
                if (StringUtils.hasText(text) && !item.getCandidateTexts().contains(text)) {
                    item.getCandidateTexts().add(text);
                }
            }
        }
        return base;
    }

    private static List<String> concatPending(List<String> a, List<String> b) {
        LinkedHashSet<String> out = new LinkedHashSet<>();
        if (a != null) {
            out.addAll(a);
        }
        if (b != null) {
            out.addAll(b);
        }
        return new ArrayList<>(out);
    }

    private List<String> selectParties(CaseSyncSnapshot sync, List<String> modelParties) {
        if (modelParties != null && !modelParties.isEmpty()) {
            return new ArrayList<>(modelParties);
        }
        return new ArrayList<>();
    }

    private FactMergeResult mergeFacts(
            CaseSyncSnapshot sync,
            List<EvidenceFact> ledgerFacts,
            List<String> modelFacts,
            List<PendingCheck> deterministicChecks) {
        LinkedHashSet<String> merged = new LinkedHashSet<>();
        if (sync != null && StringUtils.hasText(sync.getSummary())) {
            merged.add("[用户陈述] " + sync.getSummary().trim());
        }
        if (ledgerFacts != null) {
            for (EvidenceFact fact : ledgerFacts) {
                if (!P03FactTextPolicy.isMeaningfulEvidence(fact.text())) {
                    continue;
                }
                if (P03FactTextPolicy.isWeakAcceptanceLabel(fact.text())) {
                    continue;
                }
                String prefix = formatFactPrefix(fact);
                merged.add(prefix + fact.text());
            }
        }
        boolean hasAcceptanceRisk = ledgerFacts != null && ledgerFacts.stream()
                .anyMatch(f -> "ACCEPTANCE".equals(f.type()) && "RISK".equals(f.status()));
        List<String> result = P03FactDeduplicator.deduplicate(new ArrayList<>(merged));
        ensureRiskFactsPresent(result, ledgerFacts);
        P03CandidateContext candidateContext = new P03CandidateContext(
                sync == null ? null : sync.getSummary(),
                result,
                ledgerFacts,
                deterministicChecks == null ? List.of() : deterministicChecks,
                sync == null ? null : sync.getCourt(),
                sync == null ? null : sync.getJudge(),
                null,
                sync == null ? null : sync.getAnalysisFocus());
        ModelFactRouting route = routeModelFacts(modelFacts, candidateContext, hasAcceptanceRisk);
        return new FactMergeResult(result, route.pendingCandidates(), route.candidateTextsByCheckId());
    }

    private ModelFactRouting routeModelFacts(
            List<String> modelFacts, P03CandidateContext context, boolean hasAcceptanceRisk) {
        LinkedHashSet<String> pending = new LinkedHashSet<>();
        Map<String, List<String>> mergedByCheckId = new LinkedHashMap<>();
        if (modelFacts == null) {
            return new ModelFactRouting(List.of(), Map.of());
        }
        boolean usePolicy = candidateAdmissionPolicy.isEnabled();
        for (String fact : modelFacts) {
            if (!StringUtils.hasText(fact)) {
                continue;
            }
            if (usePolicy) {
                P03CandidateAdmission admission = candidateAdmissionPolicy.assess(fact, context);
                switch (admission.decision()) {
                    case DROP -> {
                        // metrics already recorded in policy
                    }
                    case MERGE_DETERMINISTIC -> {
                        if (StringUtils.hasText(admission.targetCheckId())) {
                            mergedByCheckId
                                    .computeIfAbsent(admission.targetCheckId(), k -> new ArrayList<>())
                                    .add(admission.normalizedText());
                        }
                    }
                    case ADMIT -> {
                        String candidate = "[AI归纳，待核] " + admission.normalizedText();
                        if (!isDuplicatePending(candidate, pending)) {
                            pending.add(candidate);
                        }
                    }
                }
                continue;
            }
            // 回退旧路径；shadow 仍可评估
            if (candidateAdmissionPolicy.isShadowLogEnabled()) {
                candidateAdmissionPolicy.assess(fact, context);
            }
            if (shouldDropModelFact(fact, context.ledgerFacts(), hasAcceptanceRisk)) {
                continue;
            }
            String body = stripBracketPrefix(fact).trim();
            if (!StringUtils.hasText(body)) {
                continue;
            }
            if (P03FactTextPolicy.isWeakAcceptanceLabel(body)) {
                continue;
            }
            if (matchesLedgerFact(body, context.ledgerFacts())) {
                continue;
            }
            String candidate = "[AI归纳，待核] " + body;
            if (isDuplicatePending(candidate, pending)) {
                continue;
            }
            pending.add(candidate);
        }
        return new ModelFactRouting(new ArrayList<>(pending), mergedByCheckId);
    }

    private static boolean isDuplicatePending(String candidate, LinkedHashSet<String> pending) {
        String normalized = P03FactTextPolicy.normalizeForDedup(stripBracketPrefix(candidate));
        for (String existing : pending) {
            String existingNorm = P03FactTextPolicy.normalizeForDedup(stripBracketPrefix(existing));
            if (normalized.equals(existingNorm)
                    || existingNorm.contains(normalized)
                    || normalized.contains(existingNorm)) {
                return true;
            }
        }
        return false;
    }

    private boolean shouldDropModelFact(String fact, List<EvidenceFact> ledgerFacts, boolean hasAcceptanceRisk) {
        String body = stripBracketPrefix(fact);
        if (P03FactTextPolicy.isAttachmentChromeOnly(body)) {
            return true;
        }
        if (isUnsourcedAffirmativeFinalAcceptance(fact)) {
            return true;
        }
        if (hasAcceptanceRisk && isContradictoryAcceptanceConclusion(body, ledgerFacts)) {
            return true;
        }
        if (claimsFinalAcceptanceWithoutLedgerAnchor(body, ledgerFacts)) {
            return true;
        }
        return false;
    }

    static void ensureRiskFactsPresent(List<String> merged, List<EvidenceFact> ledgerFacts) {
        if (ledgerFacts == null) {
            return;
        }
        for (EvidenceFact fact : ledgerFacts) {
            if (!"ACCEPTANCE".equals(fact.type()) || !"RISK".equals(fact.status())) {
                continue;
            }
            String formatted = formatFactPrefix(fact) + fact.text();
            boolean present = merged.stream().anyMatch(f -> f.contains("验收存在整改/关联待核")
                    && containsSameRiskContent(f, fact.text()));
            if (!present) {
                merged.add(formatted);
            }
        }
    }

    private static boolean containsSameRiskContent(String mergedFact, String riskText) {
        String normalized = P03FactTextPolicy.normalizeForDedup(riskText);
        if (!StringUtils.hasText(normalized)) {
            return mergedFact.contains("验收存在整改/关联待核");
        }
        String key = normalized.length() > 20 ? normalized.substring(0, 20) : normalized;
        return P03FactTextPolicy.normalizeForDedup(mergedFact).contains(key);
    }

    private static boolean matchesLedgerFact(String body, List<EvidenceFact> ledgerFacts) {
        if (ledgerFacts == null) {
            return false;
        }
        String normalizedBody = P03FactTextPolicy.normalizeForDedup(body);
        for (EvidenceFact fact : ledgerFacts) {
            if (fact.text() == null) {
                continue;
            }
            String normalizedLedger = P03FactTextPolicy.normalizeForDedup(fact.text());
            if (normalizedBody.equals(normalizedLedger)
                    || normalizedLedger.contains(normalizedBody)
                    || normalizedBody.contains(normalizedLedger)) {
                return true;
            }
        }
        return false;
    }

    private static boolean isContradictoryAcceptanceConclusion(String body, List<EvidenceFact> ledgerFacts) {
        for (String marker : AFFIRMATIVE_ACCEPTANCE_MARKERS) {
            if (body.contains(marker)) {
                for (String doubt : FINAL_ACCEPTANCE_DOUBT_MARKERS) {
                    if (body.contains(doubt)) {
                        return false;
                    }
                }
                return !hasStrictLedgerAnchor(body, ledgerFacts);
            }
        }
        return false;
    }

    private static boolean claimsFinalAcceptanceWithoutLedgerAnchor(String body, List<EvidenceFact> ledgerFacts) {
        if (!body.contains("终验合格") && !body.contains("验收合格")) {
            return false;
        }
        for (String doubt : FINAL_ACCEPTANCE_DOUBT_MARKERS) {
            if (body.contains(doubt)) {
                return false;
            }
        }
        return !hasStrictLedgerAnchor(body, ledgerFacts);
    }

    private static boolean hasStrictLedgerAnchor(String body, List<EvidenceFact> ledgerFacts) {
        if (ledgerFacts == null) {
            return false;
        }
        String normalizedBody = P03FactTextPolicy.normalizeForDedup(body);
        return ledgerFacts.stream()
                .filter(f -> "CONFIRMED".equals(f.status()))
                .anyMatch(f -> f.text() != null
                        && normalizedBody.contains(P03FactTextPolicy.normalizeForDedup(f.text()).substring(
                                0, Math.min(12, P03FactTextPolicy.normalizeForDedup(f.text()).length()))));
    }

    static String stripBracketPrefix(String fact) {
        if (!StringUtils.hasText(fact)) {
            return "";
        }
        Matcher m = BRACKET_PREFIX.matcher(fact.trim());
        if (m.find()) {
            return fact.trim().substring(m.end());
        }
        return fact.trim();
    }

    /** 仅拦截无来源且肯定式“终验合格”结论；保留“尚无终验合格证明”等审慎表述。 */
    static boolean isUnsourcedAffirmativeFinalAcceptance(String fact) {
        if (!StringUtils.hasText(fact)) {
            return false;
        }
        String body = stripBracketPrefix(fact);
        if (!body.contains("终验合格") && !body.contains("验收合格")) {
            return false;
        }
        for (String marker : FINAL_ACCEPTANCE_DOUBT_MARKERS) {
            if (body.contains(marker)) {
                return false;
            }
        }
        if (fact.startsWith("[材料:") || fact.startsWith("[用户陈述]")) {
            return false;
        }
        return true;
    }

    static String formatFactPrefix(EvidenceFact fact) {
        String material = fact.materialName() == null ? "材料" : fact.materialName();
        if (fact.pageNo() != null && fact.pageNo() > 0) {
            return "[材料:" + material + " · p." + fact.pageNo() + "] ";
        }
        return "[材料:" + material + "] ";
    }

    List<PendingCheck> toAiCandidates(List<String> modelPending) {
        List<PendingCheck> out = new ArrayList<>();
        if (modelPending == null) {
            return out;
        }
        for (String line : modelPending) {
            PendingCheck item = PendingCheckFactory.fromLegacyString(line, "P03SnapshotComposer");
            if (item != null) {
                out.add(item);
            }
        }
        return out;
    }

    private List<ContractPaymentPhase> deepCopyPhases(List<ContractPaymentPhase> phases) {
        List<ContractPaymentPhase> out = new ArrayList<>();
        if (phases == null) {
            return out;
        }
        for (ContractPaymentPhase phase : phases) {
            if (phase == null) {
                continue;
            }
            try {
                out.add(objectMapper.readValue(objectMapper.writeValueAsString(phase), ContractPaymentPhase.class));
            } catch (Exception e) {
                ContractPaymentPhase copy = new ContractPaymentPhase();
                copy.setPhase(phase.getPhase());
                copy.setRatio(phase.getRatio());
                copy.setAmount(phase.getAmount());
                copy.setConditions(phase.getConditions());
                copy.setSource(phase.getSource());
                out.add(copy);
            }
        }
        return out;
    }

    private CaseOrganizeSnapshot deepCopyNarrative(CaseOrganizeSnapshot narrative) {
        try {
            return objectMapper.readValue(objectMapper.writeValueAsString(narrative), CaseOrganizeSnapshot.class);
        } catch (Exception e) {
            return narrative;
        }
    }
}
