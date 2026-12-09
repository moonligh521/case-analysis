package com.moonligh.caseanalysis.service.caseanalysis.quality;

import com.moonligh.caseanalysis.domain.caseanalysis.enums.PaymentConditionStatus;
import com.moonligh.caseanalysis.domain.caseanalysis.model.ContractPaymentPhase;
import com.moonligh.caseanalysis.domain.caseanalysis.model.PaymentConditionItem;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import org.springframework.util.StringUtils;

/**
 * 付款条件状态机：唯一可将期次提升为 {@link PaymentConditionStatus#CONDITION_PROVEN} 的路径。
 */
public final class PaymentConditionStateMachine {

    private PaymentConditionStateMachine() {}

    public static List<ContractPaymentPhase> normalize(
            List<ContractPaymentPhase> phases, P03EvidenceLedger ledger) {
        List<EvidenceFact> facts = ledger == null || ledger.confirmedFacts() == null
                ? List.of()
                : ledger.confirmedFacts();
        List<ContractPaymentPhase> out = new ArrayList<>();
        if (phases == null) {
            return out;
        }
        for (ContractPaymentPhase phase : phases) {
            if (phase == null) {
                continue;
            }
            ContractPaymentPhase normalized = normalizeOne(phase, facts);
            if (normalized != null) {
                out.add(normalized);
            }
        }
        return out;
    }

    private static ContractPaymentPhase normalizeOne(ContractPaymentPhase phase, List<EvidenceFact> facts) {
        ensureLists(phase);
        if (!hasClause(phase)) {
            return null;
        }
        PaymentPhaseLedger.fillConditionItems(phase);
        LinkedHashSet<String> clauseSources = new LinkedHashSet<>(phase.getClauseSourceIds());
        if (phase.getEvidenceFactIds() != null) {
            clauseSources.addAll(phase.getEvidenceFactIds());
        }
        phase.setClauseSourceIds(new ArrayList<>(clauseSources));

        if (clauseSources.isEmpty() && !StringUtils.hasText(phase.getSource())) {
            return null;
        }

        List<PaymentConditionItem> items =
                phase.getConditionItems() == null ? List.of() : phase.getConditionItems();
        if (items.isEmpty()) {
            phase.applyConditionStatus(PaymentConditionStatus.CLAUSE_CONFIRMED);
            phase.setMissingEvidenceTypes(new ArrayList<>());
            phase.setConditionEvidenceSourceIds(new ArrayList<>());
            return phase;
        }

        LinkedHashSet<String> missing = new LinkedHashSet<>();
        LinkedHashSet<String> matchedEvidence = new LinkedHashSet<>();
        boolean conflicted = false;
        boolean allProven = true;

        Set<String> clauseIdSet = Set.copyOf(clauseSources);
        for (PaymentConditionItem item : items) {
            if (item == null || !StringUtils.hasText(item.getCode())) {
                continue;
            }
            MatchResult match = matchCondition(item, facts, clauseIdSet);
            if (match.conflicted()) {
                conflicted = true;
                allProven = false;
            } else if (match.proven()) {
                matchedEvidence.addAll(match.sourceIds());
                item.setProofStatus("PROVEN");
                if (item.getEvidenceFactIds() == null) {
                    item.setEvidenceFactIds(new ArrayList<>());
                }
                for (String id : match.sourceIds()) {
                    if (!item.getEvidenceFactIds().contains(id)) {
                        item.getEvidenceFactIds().add(id);
                    }
                }
            } else {
                allProven = false;
                missing.add(item.getCode());
                item.setProofStatus("UNPROVEN");
            }
        }

        phase.setConditionEvidenceSourceIds(new ArrayList<>(matchedEvidence));
        phase.setMissingEvidenceTypes(new ArrayList<>(missing));

        if (conflicted) {
            phase.applyConditionStatus(PaymentConditionStatus.CONFLICTED);
        } else if (allProven && missing.isEmpty()) {
            phase.applyConditionStatus(PaymentConditionStatus.CONDITION_PROVEN);
        } else if (!missing.isEmpty()) {
            phase.applyConditionStatus(PaymentConditionStatus.UNPROVEN);
        } else {
            phase.applyConditionStatus(PaymentConditionStatus.CLAUSE_CONFIRMED);
        }
        return phase;
    }

    private static boolean hasClause(ContractPaymentPhase phase) {
        return StringUtils.hasText(phase.getPhase())
                || StringUtils.hasText(phase.getConditions())
                || (phase.getClauseSourceIds() != null && !phase.getClauseSourceIds().isEmpty())
                || (phase.getEvidenceFactIds() != null && !phase.getEvidenceFactIds().isEmpty())
                || StringUtils.hasText(phase.getSource());
    }

    private static void ensureLists(ContractPaymentPhase phase) {
        if (phase.getClauseSourceIds() == null) {
            phase.setClauseSourceIds(new ArrayList<>());
        }
        if (phase.getConditionEvidenceSourceIds() == null) {
            phase.setConditionEvidenceSourceIds(new ArrayList<>());
        }
        if (phase.getMissingEvidenceTypes() == null) {
            phase.setMissingEvidenceTypes(new ArrayList<>());
        }
        if (phase.getEvidenceFactIds() == null) {
            phase.setEvidenceFactIds(new ArrayList<>());
        }
        if (phase.getConditionItems() == null) {
            phase.setConditionItems(new ArrayList<>());
        }
    }

    private static MatchResult matchCondition(
            PaymentConditionItem item, List<EvidenceFact> facts, Set<String> clauseSourceIds) {
        String code = item.getCode().trim().toUpperCase(Locale.ROOT);
        boolean sawPositive = false;
        boolean sawNegative = false;
        LinkedHashSet<String> ids = new LinkedHashSet<>();
        for (EvidenceFact fact : facts) {
            if (fact == null) {
                continue;
            }
            // 条款原文本身不能充当验收/发票等成就证据；签约条件除外。
            if (StringUtils.hasText(fact.sourceFactId())
                    && clauseSourceIds.contains(fact.sourceFactId())
                    && !"CONTRACT_SIGNED".equals(code)) {
                continue;
            }
            if (!matchesType(code, fact)) {
                continue;
            }
            if (isNegative(fact)) {
                sawNegative = true;
                if (StringUtils.hasText(fact.sourceFactId())) {
                    ids.add(fact.sourceFactId());
                }
            } else if (isPositive(fact)) {
                sawPositive = true;
                if (StringUtils.hasText(fact.sourceFactId())) {
                    ids.add(fact.sourceFactId());
                }
            }
        }
        if (sawPositive && sawNegative) {
            return MatchResult.conflict(ids);
        }
        if (sawPositive) {
            return MatchResult.proven(ids);
        }
        return MatchResult.missing();
    }

    private static boolean matchesType(String code, EvidenceFact fact) {
        String type = fact.type() == null ? "" : fact.type().toUpperCase(Locale.ROOT);
        String text = fact.text() == null ? "" : fact.text();
        return switch (code) {
            case "INITIAL_ACCEPTANCE", "FINAL_ACCEPTANCE", "ACCEPTANCE" -> "ACCEPTANCE".equals(type);
            case "INVOICE_DELIVERED" ->
                    type.contains("INVOICE") || textContainsAny(text, "已开具发票", "发票已送达", "发票已开");
            case "CONTRACT_SIGNED" ->
                    "CONTRACT".equals(type) || "PARTY".equals(type)
                            || textContainsAny(text, "签约", "签订");
            case "GOODS_DELIVERED" ->
                    "DELIVERY".equals(type) || textContainsAny(text, "到货", "交付完成");
            case "WARRANTY_EXPIRED", "NO_UNRESOLVED_QUALITY_DEFECT" ->
                    "WARRANTY".equals(type) || "QUALITY".equals(type);
            case "UPSTREAM_PAYMENT", "PAYMENT_CONDITION" ->
                    "PAYMENT".equals(type) || "PERFORMANCE".equals(type);
            case "INSTALLATION_COMPLETED" -> text.contains("安装");
            default -> type.contains(code) || textContainsCodeToken(code, text);
        };
    }

    private static boolean textContainsAny(String text, String... tokens) {
        if (!StringUtils.hasText(text)) {
            return false;
        }
        for (String token : tokens) {
            if (text.contains(token)) {
                return true;
            }
        }
        return false;
    }

    private static boolean textContainsCodeToken(String code, String text) {
        return StringUtils.hasText(text) && text.toUpperCase(Locale.ROOT).contains(code);
    }

    private static boolean isPositive(EvidenceFact fact) {
        String status = fact.status() == null ? "" : fact.status().toUpperCase(Locale.ROOT);
        if ("RISK".equals(status)) {
            return false;
        }
        String text = fact.text() == null ? "" : fact.text();
        if (text.contains("整改") || text.contains("不能单独证明") || text.contains("待核")) {
            return false;
        }
        return "CONFIRMED".equals(status) || "TO_VERIFY".equals(status) || !StringUtils.hasText(status);
    }

    private static boolean isNegative(EvidenceFact fact) {
        String status = fact.status() == null ? "" : fact.status().toUpperCase(Locale.ROOT);
        if ("RISK".equals(status)) {
            return true;
        }
        String text = fact.text() == null ? "" : fact.text();
        return text.contains("整改") || text.contains("不能单独证明") || text.contains("相反") || text.contains("未验收");
    }

    private record MatchResult(boolean proven, boolean conflicted, Set<String> sourceIds) {
        static MatchResult proven(Set<String> ids) {
            return new MatchResult(true, false, ids);
        }

        static MatchResult conflict(Set<String> ids) {
            return new MatchResult(false, true, ids);
        }

        static MatchResult missing() {
            return new MatchResult(false, false, Set.of());
        }
    }
}
