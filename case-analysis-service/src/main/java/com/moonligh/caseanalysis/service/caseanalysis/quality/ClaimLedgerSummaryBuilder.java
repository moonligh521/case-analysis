package com.moonligh.caseanalysis.service.caseanalysis.quality;

import com.moonligh.caseanalysis.domain.caseanalysis.model.CaseOrganizeSnapshot;
import com.moonligh.caseanalysis.domain.caseanalysis.model.ClaimItem;
import com.moonligh.caseanalysis.domain.caseanalysis.model.ContractPaymentPhase;
import com.moonligh.caseanalysis.domain.caseanalysis.model.FactItem;
import com.moonligh.caseanalysis.domain.caseanalysis.model.PartyResolution;
import com.moonligh.caseanalysis.infra.caseanalysis.CaseAnalysisSessionDocument;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

/**
 * P08 服务端诉请/期款摘要：模型只能消费，不得重新计算或覆盖金额。
 */
@Component
public class ClaimLedgerSummaryBuilder {

    public Map<String, Object> build(CaseAnalysisSessionDocument doc) {
        Map<String, Object> summary = new LinkedHashMap<>();
        summary.put("contextVersion", "CLAIM-LEDGER-SUMMARY-V1");
        summary.put("rule", "本摘要由服务端生成；模型不得重算金额，不得把 UNPROVEN/PENDING_VERIFY 写成应支付/已逾期/当然支持。");
        List<Map<String, Object>> claimRows = new ArrayList<>();
        for (ClaimItem item : doc == null || doc.getClaimLedger() == null ? List.<ClaimItem>of() : doc.getClaimLedger()) {
            if (item == null) continue;
            item.syncAmountAliases();
            Map<String, Object> row = new LinkedHashMap<>();
            row.put("claimId", item.getClaimId());
            row.put("type", item.getType());
            row.put("assertedAmount", item.getAssertedAmount());
            row.put("provenDueAmount", item.getProvenDueAmount());
            row.put("currency", item.getCurrency() == null ? "CNY" : item.getCurrency());
            row.put("calculation", clip(item.getCalculation(), 120));
            row.put("status", item.getStatus());
            row.put("evidenceIds", item.getEvidenceIds() == null ? List.of() : item.getEvidenceIds());
            row.put("missingEvidence", item.getMissingEvidence() == null ? List.of() : item.getMissingEvidence());
            if ("INTEREST".equals(item.getType()) || "LIQUIDATED_DAMAGES".equals(item.getType())) {
                row.put("calculationGate", calculationComplete(item.getCalculation())
                        ? "READY"
                        : "待核：利息/违约金须具备本金基数、利率或比例、起止日");
            }
            claimRows.add(row);
        }
        summary.put("claims", claimRows);
        List<Map<String, Object>> phaseRows = new ArrayList<>();
        CaseOrganizeSnapshot org = doc == null ? null : doc.getOrganize();
        for (ContractPaymentPhase phase : org == null || org.getPaymentPhases() == null
                ? List.<ContractPaymentPhase>of() : org.getPaymentPhases()) {
            if (phase == null) continue;
            Map<String, Object> row = new LinkedHashMap<>();
            row.put("phase", phase.getPhase());
            row.put("ratio", phase.getRatio());
            row.put("assertedAmount", phase.getAmount());
            row.put("provenDueAmount", "PROVEN".equalsIgnoreCase(phase.getConditionStatus()) ? phase.getAmount() : null);
            row.put("currency", "CNY");
            // 摘要只给条件码；条款原文留 organize 账本，P08 分片按期注入全文。
            row.put("conditionCodes", conditionCodes(phase));
            row.put("status", StringUtils.hasText(phase.getConditionStatus()) ? phase.getConditionStatus() : "UNPROVEN");
            row.put("claimStatus", phase.getClaimStatus());
            row.put("evidenceIds", phase.getEvidenceFactIds() == null ? List.of() : phase.getEvidenceFactIds());
            row.put("missingEvidence", phase.getMissingEvidenceTypes() == null || phase.getMissingEvidenceTypes().isEmpty()
                    ? ("PROVEN".equalsIgnoreCase(phase.getConditionStatus())
                            ? List.of()
                            : List.of("付款条件成就证据"))
                    : phase.getMissingEvidenceTypes());
            row.put("displayMode", unprovenDisplayMode(phase.getConditionStatus()));
            phaseRows.add(row);
        }
        summary.put("paymentPhases", phaseRows);
        summary.put("partyResolutions", partyRows(doc));
        summary.put("unresolvedFacts", unresolvedFacts(doc));
        return summary;
    }

    private static String clip(String raw, int max) {
        if (!StringUtils.hasText(raw) || raw.length() <= max) {
            return raw == null ? "" : raw;
        }
        return raw.substring(0, max - 1) + "…";
    }

    private static List<String> conditionCodes(ContractPaymentPhase phase) {
        List<String> codes = new ArrayList<>();
        if (phase.getConditionItems() == null) {
            return codes;
        }
        for (var item : phase.getConditionItems()) {
            if (item == null || !StringUtils.hasText(item.getCode())) {
                continue;
            }
            String status = StringUtils.hasText(item.getProofStatus()) ? item.getProofStatus() : "UNPROVEN";
            codes.add(item.getCode() + ":" + status);
        }
        return codes;
    }

    private static String unprovenDisplayMode(String status) {
        if ("PROVEN".equalsIgnoreCase(status)) return "DUE_ALLOWED";
        return "ASSERTION_ONLY";
    }

    private static boolean calculationComplete(String calculation) {
        if (!StringUtils.hasText(calculation)) return false;
        String text = calculation.toLowerCase(Locale.ROOT);
        boolean hasBase = text.contains("本金") || text.contains("基数") || text.matches(".*\\d+.*");
        boolean hasRate = text.contains("利率") || text.contains("%") || text.contains("比例") || text.contains("万分");
        boolean hasPeriod = text.contains("起") || text.contains("至") || text.contains("止") || text.contains("待核");
        return hasBase && hasRate && hasPeriod;
    }

    private static List<Map<String, Object>> partyRows(CaseAnalysisSessionDocument doc) {
        List<Map<String, Object>> out = new ArrayList<>();
        for (PartyResolution party : doc == null || doc.getPartyResolutions() == null
                ? List.<PartyResolution>of() : doc.getPartyResolutions()) {
            if (party == null) continue;
            Map<String, Object> row = new LinkedHashMap<>();
            row.put("partyId", party.getPartyId());
            row.put("canonicalName", party.getCanonicalName());
            row.put("relation", party.getRelation());
            row.put("status", party.getStatus());
            row.put("usableAsDebtSubject", "PROVEN".equals(party.getStatus())
                    && ("CONTRACT_PARTY".equals(party.getRelation()) || "ACTUAL_PERFORMER".equals(party.getRelation())));
            out.add(row);
        }
        return out;
    }

    private static List<Map<String, Object>> unresolvedFacts(CaseAnalysisSessionDocument doc) {
        List<Map<String, Object>> out = new ArrayList<>();
        for (FactItem fact : doc == null || doc.getFactLedger() == null ? List.<FactItem>of() : doc.getFactLedger()) {
            if (fact == null) continue;
            if ((fact.getConflictsWith() != null && !fact.getConflictsWith().isEmpty())
                    || "UNRESOLVED".equals(fact.getStatus())
                    || "PENDING_VERIFY".equals(fact.getStatus())) {
                Map<String, Object> row = new LinkedHashMap<>();
                row.put("factId", fact.getFactId());
                row.put("status", fact.getStatus());
                row.put("statement", clip(fact.getStatement(), 80));
                row.put("conflictsWith", fact.getConflictsWith());
                out.add(row);
                if (out.size() >= 5) {
                    break;
                }
            }
        }
        return out;
    }

    /** 供前端直接渲染的扁平行（诉请 + 期款）。 */
    public List<Map<String, Object>> flatRows(CaseAnalysisSessionDocument doc) {
        Map<String, Object> summary = build(doc);
        List<Map<String, Object>> rows = new ArrayList<>();
        @SuppressWarnings("unchecked")
        List<Map<String, Object>> claims = (List<Map<String, Object>>) summary.getOrDefault("claims", List.of());
        rows.addAll(claims);
        @SuppressWarnings("unchecked")
        List<Map<String, Object>> phases = (List<Map<String, Object>>) summary.getOrDefault("paymentPhases", List.of());
        for (Map<String, Object> phase : phases) {
            Map<String, Object> row = new LinkedHashMap<>(phase);
            row.put("type", "PAYMENT_PHASE");
            rows.add(row);
        }
        return rows;
    }

    public static boolean isDueLanguageBlocked(String text, String status) {
        if (!StringUtils.hasText(text)) return false;
        if ("PROVEN".equalsIgnoreCase(status) || "VERIFIED".equalsIgnoreCase(status)) return false;
        String t = text;
        return t.contains("应支付") || t.contains("已逾期") || t.contains("当然支持")
                || t.contains("应当支付") || t.contains("已到期");
    }
}
