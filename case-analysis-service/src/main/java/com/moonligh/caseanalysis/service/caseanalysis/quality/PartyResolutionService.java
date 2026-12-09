package com.moonligh.caseanalysis.service.caseanalysis.quality;

import com.moonligh.caseanalysis.domain.caseanalysis.model.EvidenceRef;
import com.moonligh.caseanalysis.domain.caseanalysis.model.EvidenceSnapshot;
import com.moonligh.caseanalysis.domain.caseanalysis.model.PartyResolution;
import com.moonligh.caseanalysis.domain.caseanalysis.req.PartyResolutionConfirmReq;
import com.moonligh.caseanalysis.domain.caseanalysis.req.PartyResolutionRejectReq;
import com.moonligh.caseanalysis.infra.caseanalysis.CaseAnalysisSessionDocument;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.UUID;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

/**
 * 主体映射人工确认：只更新 PartyResolution，不静默改 OCR 原文；确认后标记成果需重审。
 */
@Component
public class PartyResolutionService {

    public PartyResolution confirm(CaseAnalysisSessionDocument doc, PartyResolutionConfirmReq req) {
        PartyResolution party = requireParty(doc, req.getPartyId());
        List<String> evidenceIds = req.getEvidenceIds() == null ? List.of() : req.getEvidenceIds();
        validateEvidenceIds(doc, evidenceIds);
        if (req.getAliases() != null && !req.getAliases().isEmpty()) {
            party.setAliases(new ArrayList<>(new LinkedHashSet<>(req.getAliases().stream()
                    .filter(StringUtils::hasText).map(String::trim).toList())));
        }
        if (StringUtils.hasText(req.getUnifiedSocialCreditCode())) {
            party.setUnifiedSocialCreditCode(req.getUnifiedSocialCreditCode().trim());
        }
        if (StringUtils.hasText(req.getRelation())) {
            party.setRelation(normalizeRelation(req.getRelation()));
            syncRelationshipTypes(party);
        }
        String status = StringUtils.hasText(req.getStatus()) ? req.getStatus().trim().toUpperCase(Locale.ROOT) : "PROVEN";
        if (!Set.of("PROVEN", "PENDING_VERIFY", "REJECTED").contains(status)) {
            throw new IllegalArgumentException("status 仅支持 PROVEN / PENDING_VERIFY / REJECTED");
        }
        if ("PROVEN".equals(status) && evidenceIds.isEmpty() && party.getEvidenceIds().isEmpty()) {
            throw new IllegalArgumentException("确认 PROVEN 至少需要一条属于当前 EvidenceSnapshot 的 evidenceId");
        }
        if (!evidenceIds.isEmpty()) {
            party.setEvidenceIds(new ArrayList<>(new LinkedHashSet<>(evidenceIds)));
            party.setRelationshipEvidenceIds(new ArrayList<>(party.getEvidenceIds()));
        }
        party.setStatus(status);
        party.setConfirmedBy(StringUtils.hasText(req.getConfirmedBy()) ? req.getConfirmedBy() : "lawyer");
        party.setConfirmedAt(LocalDateTime.now());
        party.setConfirmationNote(req.getNote());
        markResultsNeedReview(doc);
        advanceFactRevision(doc);
        return party;
    }

    public PartyResolution reject(CaseAnalysisSessionDocument doc, PartyResolutionRejectReq req) {
        PartyResolution party = requireParty(doc, req.getPartyId());
        party.setStatus("REJECTED");
        party.setConfirmedBy(StringUtils.hasText(req.getConfirmedBy()) ? req.getConfirmedBy() : "lawyer");
        party.setConfirmedAt(LocalDateTime.now());
        party.setConfirmationNote(req.getNote());
        markResultsNeedReview(doc);
        advanceFactRevision(doc);
        return party;
    }

    private static PartyResolution requireParty(CaseAnalysisSessionDocument doc, String partyId) {
        if (doc.getPartyResolutions() == null) {
            doc.setPartyResolutions(new ArrayList<>());
        }
        return doc.getPartyResolutions().stream()
                .filter(p -> p != null && partyId.equals(p.getPartyId()))
                .findFirst()
                .orElseThrow(() -> new IllegalArgumentException("未找到主体映射 partyId=" + partyId));
    }

    static void validateEvidenceIds(CaseAnalysisSessionDocument doc, List<String> evidenceIds) {
        if (evidenceIds == null || evidenceIds.isEmpty()) return;
        EvidenceSnapshot snapshot = doc.getEvidenceSnapshot();
        if (snapshot == null || snapshot.getEvidence() == null || snapshot.getEvidence().isEmpty()) {
            throw new IllegalArgumentException("当前会话尚无 EvidenceSnapshot，无法核验证据引用");
        }
        Set<String> allowed = new HashSet<>();
        for (EvidenceRef ref : snapshot.getEvidence()) {
            if (ref != null && StringUtils.hasText(ref.getEvidenceId())) {
                allowed.add(ref.getEvidenceId());
            }
        }
        for (String id : evidenceIds) {
            if (!StringUtils.hasText(id)) continue;
            if (!allowed.contains(id.trim())) {
                throw new IllegalArgumentException("evidenceId 不属于当前 EvidenceSnapshot: " + id);
            }
        }
    }

    private static void markResultsNeedReview(CaseAnalysisSessionDocument doc) {
        // 只标记成果相对账本版本过期，不自动重跑全链路。
        if (doc.getResults() == null) return;
        Long rev = doc.getOrganizeRev() == null ? 0L : doc.getOrganizeRev();
        doc.setOrganizeRev(rev + 1);
    }

    private static void advanceFactRevision(CaseAnalysisSessionDocument doc) {
        long next = (doc.getFactRevision() == null ? 0L : doc.getFactRevision()) + 1L;
        String revision = String.valueOf(next);
        doc.setFactRevision(next);
        if (doc.getOrganize() != null) {
            doc.getOrganize().setLedgerFactRevision(revision);
            if (doc.getOrganize().getPropositions() != null) {
                doc.getOrganize().getPropositions().forEach(row -> {
                    if (row != null) row.setRevision(revision);
                });
            }
            if (doc.getOrganize().getElements() != null) {
                doc.getOrganize().getElements().forEach(row -> {
                    if (row != null) row.setRevision(revision);
                });
            }
        }
        doc.setEvidenceMatrix(new ArrayList<>());
        doc.setResultProjectionRevision(null);
        doc.setResultProjectionFailures(new java.util.LinkedHashMap<>());
        doc.setResultProjectionCompletedTabs(new java.util.LinkedHashSet<>());
    }

    private static String normalizeRelation(String relation) {
        String value = relation.trim().toUpperCase(Locale.ROOT);
        return switch (value) {
            case "CONTRACT", "CONTRACT_PARTY" -> "CONTRACT_PARTY";
            case "PROJECT", "PROJECT_PARTY" -> "PROJECT_PARTY";
            case "ACTUAL_PERFORMER", "PERFORMER" -> "ACTUAL_PERFORMER";
            case "AFFILIATE" -> "AFFILIATE";
            default -> "UNKNOWN";
        };
    }

    private static void syncRelationshipTypes(PartyResolution party) {
        List<String> types = new ArrayList<>(party.getRelationshipTypes() == null ? List.of() : party.getRelationshipTypes());
        String rel = party.getRelation();
        if ("CONTRACT_PARTY".equals(rel) && !types.contains("CONTRACT")) types.add("CONTRACT");
        if ("PROJECT_PARTY".equals(rel) && !types.contains("PROJECT")) types.add("PROJECT");
        party.setRelationshipTypes(new ArrayList<>(new LinkedHashSet<>(types)));
    }
}
