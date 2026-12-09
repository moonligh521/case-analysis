package com.moonligh.caseanalysis.service.caseanalysis.quality;

import com.moonligh.caseanalysis.domain.caseanalysis.model.EvidenceRef;
import com.moonligh.caseanalysis.domain.caseanalysis.model.EvidenceSnapshot;
import com.moonligh.caseanalysis.domain.caseanalysis.model.FactItem;
import com.moonligh.caseanalysis.domain.caseanalysis.req.FactLedgerResolveConflictReq;
import com.moonligh.caseanalysis.infra.caseanalysis.CaseAnalysisSessionDocument;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

/**
 * 事实冲突人工裁决：仅 ACCEPTED 且至少一条已核验证据可升为 VERIFIED；UNRESOLVED 不得进入付款条件成就。
 */
@Component
public class FactLedgerConflictService {

    public FactItem resolve(CaseAnalysisSessionDocument doc, FactLedgerResolveConflictReq req) {
        FactItem fact = requireFact(doc, req.getFactId());
        String resolution = req.getResolution().trim().toUpperCase(Locale.ROOT);
        if (!Set.of("ACCEPTED", "REJECTED", "UNRESOLVED").contains(resolution)) {
            throw new IllegalArgumentException("resolution 仅支持 ACCEPTED / REJECTED / UNRESOLVED");
        }
        List<String> evidenceIds = req.getEvidenceIds() == null ? List.of() : req.getEvidenceIds();
        PartyResolutionService.validateEvidenceIds(doc, evidenceIds);
        if (!evidenceIds.isEmpty()) {
            LinkedHashSet<String> merged = new LinkedHashSet<>(fact.getEvidenceIds() == null ? List.of() : fact.getEvidenceIds());
            merged.addAll(evidenceIds.stream().filter(StringUtils::hasText).map(String::trim).toList());
            fact.setEvidenceIds(new ArrayList<>(merged));
        }
        fact.setResolution(resolution);
        fact.setResolutionNote(req.getNote());
        fact.setResolvedBy(StringUtils.hasText(req.getResolvedBy()) ? req.getResolvedBy() : "lawyer");
        fact.setResolvedAt(LocalDateTime.now());
        switch (resolution) {
            case "ACCEPTED" -> {
                if (!hasVerifiedEvidence(doc, fact.getEvidenceIds())) {
                    throw new IllegalArgumentException("ACCEPTED 事实至少需要一条已核验（VERIFIED/CITABLE_FOR_P07）证据");
                }
                fact.setStatus("VERIFIED");
                suppressConflicts(doc, fact);
            }
            case "REJECTED" -> fact.setStatus("REJECTED");
            default -> fact.setStatus("UNRESOLVED");
        }
        CaseFactBridge.mergeLawyerConfirmedFacts(List.of(fact), doc.getEvidenceSnapshot(), doc.getOrganize());
        doc.setOrganizeRev((doc.getOrganizeRev() == null ? 0L : doc.getOrganizeRev()) + 1);
        return fact;
    }

    private static FactItem requireFact(CaseAnalysisSessionDocument doc, String factId) {
        if (doc.getFactLedger() == null) {
            throw new IllegalArgumentException("事实账本为空");
        }
        return doc.getFactLedger().stream()
                .filter(f -> f != null && factId.equals(f.getFactId()))
                .findFirst()
                .orElseThrow(() -> new IllegalArgumentException("未找到事实 factId=" + factId));
    }

    private static boolean hasVerifiedEvidence(CaseAnalysisSessionDocument doc, List<String> evidenceIds) {
        if (evidenceIds == null || evidenceIds.isEmpty()) return false;
        EvidenceSnapshot snapshot = doc.getEvidenceSnapshot();
        if (snapshot == null || snapshot.getEvidence() == null) return false;
        Set<String> verified = new HashSet<>();
        for (EvidenceRef ref : snapshot.getEvidence()) {
            if (ref == null || !StringUtils.hasText(ref.getEvidenceId())) continue;
            String status = ref.getStatus() == null ? "" : ref.getStatus().toUpperCase(Locale.ROOT);
            if ("VERIFIED".equals(status)
                    || "CITABLE_FOR_P07".equals(status)
                    || "SNAPSHOT_FROZEN".equals(status)) {
                verified.add(ref.getEvidenceId());
            }
        }
        return evidenceIds.stream().anyMatch(verified::contains);
    }

    private static void suppressConflicts(CaseAnalysisSessionDocument doc, FactItem accepted) {
        if (accepted.getConflictsWith() == null) return;
        for (FactItem other : doc.getFactLedger()) {
            if (other == null || accepted.getFactId().equals(other.getFactId())) continue;
            if (accepted.getConflictsWith().contains(other.getFactId())
                    && !"VERIFIED".equals(other.getStatus())
                    && !"REJECTED".equals(other.getStatus())) {
                other.setStatus("UNRESOLVED");
                other.setResolution("UNRESOLVED");
            }
        }
    }
}
