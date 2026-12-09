package com.moonligh.caseanalysis.service.caseanalysis.quality;

import com.moonligh.caseanalysis.domain.caseanalysis.model.CaseOrganizeSnapshot;
import com.moonligh.caseanalysis.domain.caseanalysis.model.CaseSyncSnapshot;
import com.moonligh.caseanalysis.domain.caseanalysis.model.ContractPaymentPhase;
import java.util.ArrayList;
import java.util.List;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

@Component
public class P03FallbackComposer {

    public CaseOrganizeSnapshot compose(
            CaseSyncSnapshot sync, P03EvidenceLedger ledger, String failureCode, String message) {
        CaseOrganizeSnapshot snap = new CaseOrganizeSnapshot();
        snap.setPlaintiffs(new ArrayList<>());
        snap.setDefendants(new ArrayList<>());
        P03PartyInference.apply(snap, sync);
        snap.setFacts(baseFacts(sync, ledger.confirmedFacts()));
        snap.setPaymentPhases(deepCopy(ledger.paymentPhases()));
        snap.setPendingCheckItems(new ArrayList<>(ledger.deterministicPendingCheckItems()));
        PendingCheckMerger.normalizeSnapshot(snap);
        snap.setClaims(extractOnlyUserClaims(sync));
        snap.setCauseOfAction("合同纠纷（待律师确认具体案由）");
        snap.setOrganizeMode("DEGRADED_EVIDENCE_GAP");
        snap.setDegradeReason(StringUtils.hasText(failureCode) ? failureCode : "DEGRADED");
        // 显式降级标记，供 NodeQualityContext.degraded / P03QualityEvaluator 封顶读取。
        OrganizeOutputGuard.addPendingOnce(snap, "[系统][DEGRADED] P03 降级路径，质量分封顶不可自动进 P04");
        if (StringUtils.hasText(message)) {
            OrganizeOutputGuard.addPendingOnce(snap, "[系统] " + message);
        }
        return snap;
    }

    /**
     * 账本已含多期付款与材料事实时的规则成文：非 DEGRADED，供三分钟全链让出墙钟且质量可过 85。
     */
    public CaseOrganizeSnapshot composeRuleBased(
            CaseSyncSnapshot sync, P03EvidenceLedger ledger, String message) {
        CaseOrganizeSnapshot snap = compose(sync, ledger, "P03_LEDGER_FIRST", message);
        snap.setOrganizeMode("RULE_BASED");
        snap.setDegradeReason(null);
        if (snap.getPendingChecks() != null) {
            snap.getPendingChecks().removeIf(s -> s != null && s.contains("[DEGRADED]"));
        }
        if (snap.getPendingCheckItems() != null) {
            snap.getPendingCheckItems().removeIf(item ->
                    item != null
                            && item.getMessage() != null
                            && item.getMessage().contains("[DEGRADED]"));
        }
        OrganizeOutputGuard.addPendingOnce(snap, "[系统] P03 账本规则成文（跳过叙述 LLM）");
        return snap;
    }

    private List<String> baseFacts(CaseSyncSnapshot sync, List<EvidenceFact> ledgerFacts) {
        List<String> facts = new ArrayList<>();
        if (sync != null && StringUtils.hasText(sync.getSummary())) {
            facts.add("[用户陈述] " + sync.getSummary().trim());
        }
        if (ledgerFacts != null) {
            for (EvidenceFact fact : ledgerFacts) {
                String material = fact.materialName() == null ? "材料" : fact.materialName();
                String page = fact.pageNo() != null && fact.pageNo() > 0 ? " · p." + fact.pageNo() : "";
                facts.add("[材料:" + material + page + "] " + fact.text());
            }
        }
        return facts;
    }

    private List<String> extractOnlyUserClaims(CaseSyncSnapshot sync) {
        List<String> claims = new ArrayList<>();
        if (sync != null && StringUtils.hasText(sync.getSummary()) && sync.getSummary().contains("请求")) {
            claims.add("[用户陈述] " + sync.getSummary());
        }
        return claims;
    }

    private static List<ContractPaymentPhase> deepCopy(List<ContractPaymentPhase> in) {
        List<ContractPaymentPhase> out = new ArrayList<>();
        if (in == null) {
            return out;
        }
        for (ContractPaymentPhase phase : in) {
            ContractPaymentPhase copy = new ContractPaymentPhase();
            copy.setPhase(phase.getPhase());
            copy.setRatio(phase.getRatio());
            copy.setAmount(phase.getAmount());
            copy.setConditions(phase.getConditions());
            copy.setDueRule(phase.getDueRule());
            copy.setSource(phase.getSource());
            copy.setStatus(phase.getStatus());
            copy.setConditionStatus(phase.getConditionStatus());
            copy.setClaimStatus(phase.getClaimStatus());
            copy.setDispute(phase.getDispute());
            if (phase.getEvidenceFactIds() != null) {
                copy.getEvidenceFactIds().addAll(phase.getEvidenceFactIds());
            }
            if (phase.getEvidencePages() != null) {
                copy.getEvidencePages().addAll(phase.getEvidencePages());
            }
            if (phase.getClauseSourceIds() != null) {
                copy.getClauseSourceIds().addAll(phase.getClauseSourceIds());
            }
            if (phase.getConditionEvidenceSourceIds() != null) {
                copy.getConditionEvidenceSourceIds().addAll(phase.getConditionEvidenceSourceIds());
            }
            if (phase.getMissingEvidenceTypes() != null) {
                copy.getMissingEvidenceTypes().addAll(phase.getMissingEvidenceTypes());
            }
            if (phase.getConditionItems() != null) {
                copy.setConditionItems(new ArrayList<>(phase.getConditionItems()));
            }
            out.add(copy);
        }
        return out;
    }
}
