package com.moonligh.caseanalysis.service.caseanalysis.quality;

import com.moonligh.caseanalysis.domain.caseanalysis.model.EvidenceRef;
import com.moonligh.caseanalysis.domain.caseanalysis.model.CanonicalEvidenceType;
import com.moonligh.caseanalysis.domain.caseanalysis.model.EvidenceSnapshot;
import com.moonligh.caseanalysis.domain.caseanalysis.model.SourceRef;
import com.moonligh.caseanalysis.domain.caseanalysis.model.StatuteResolutionTask;
import com.moonligh.caseanalysis.domain.document.res.DocumentPanelItem;
import com.moonligh.caseanalysis.infra.caseanalysis.CaseAnalysisSessionDocument;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

/** 成果生成前冻结统一证据快照，P11 以此作为唯一引用白名单。 */
@Component
public class EvidenceSnapshotProjector {
    public static Set<String> producedEvidenceTypes() {
        return CanonicalEvidenceType.producedTypes();
    }

    public void refresh(CaseAnalysisSessionDocument doc, List<DocumentPanelItem> statutes, List<DocumentPanelItem> cases) {
        refresh(doc, statutes, cases, false);
    }

    /** force=true 时跳过 hash 短路，用于法条闭环后 P11 前重建白名单。 */
    public void refresh(CaseAnalysisSessionDocument doc, List<DocumentPanelItem> statutes,
            List<DocumentPanelItem> cases, boolean force) {
        if (doc == null) return;
        List<EvidenceRef> rows = new ArrayList<>();
        if (doc.getSync() != null && doc.getSync().getAttachmentFactPacks() != null) for (String pack : doc.getSync().getAttachmentFactPacks()) {
            try {
                var root = new com.fasterxml.jackson.databind.ObjectMapper().readTree(pack);
                add(rows, root.path("attachmentId").asText(""), CanonicalEvidenceType.ATTACHMENT.code(), "upload", root.path("fileName").asText(""), root.path("fileName").asText(""), "VERIFIED", null);
                for (var fact : root.path("facts")) add(rows, fact.path("factId").asText(""), CanonicalEvidenceType.FACT.code(), "OCR",
                        root.path("fileName").asText("") + ":p." + fact.path("pageFrom").asInt(0),
                        root.path("fileName").asText(""), "VERIFIED", null);
            } catch (Exception ignored) { }
        }
        addCurrentFactLedger(rows, doc);
        Set<String> citableKeys = citableStatuteKeys(doc.getStatuteResolutionTasks());
        addStatuteHits(rows, statutes, citableKeys);
        addHits(rows, cases, CanonicalEvidenceType.CASE.code());
        String contentHash = Integer.toHexString(rows.stream()
                .map(ref -> ref.getEvidenceId() + "|" + ref.getStatus() + "|" + ref.getResolutionState()
                        + "|" + ref.getLocator() + "|" + ref.getDisplayName())
                .collect(Collectors.joining("\n")).hashCode());
        String factRevision = String.valueOf(doc.getFactRevision() == null ? 0L : doc.getFactRevision());
        if (!force && doc.getEvidenceSnapshot() != null
                && factRevision.equals(doc.getEvidenceSnapshot().getSourceRevision())
                && contentHash.equals(doc.getEvidenceSnapshot().getHash())
                && StringUtils.hasText(doc.getEvidenceSnapshot().getSnapshotId())) return;
        EvidenceSnapshot snapshot = new EvidenceSnapshot();
        snapshot.setSnapshotId("evidence-" + UUID.randomUUID());
        snapshot.setSessionId(doc.getSessionId());
        snapshot.setRetrievalRunId(doc.getRetrievalRunId());
        snapshot.setSourceRevision(factRevision);
        snapshot.setCreatedAt(LocalDateTime.now());
        snapshot.setEvidence(rows);
        snapshot.setHash(contentHash);
        doc.setEvidenceSnapshot(snapshot);
    }

    private static void addCurrentFactLedger(List<EvidenceRef> rows, CaseAnalysisSessionDocument doc) {
        if (doc.getOrganize() == null) return;
        if (doc.getOrganize().getPropositions() != null) {
            doc.getOrganize().getPropositions().forEach(proposition -> {
                if (proposition == null) {
                    return;
                }
                addSourceRefs(rows, proposition.getSourceRefs());
                // P04/P05 常把 CF-/ER-CF* 写入 evidenceIds；必须进入快照白名单，否则 STEP3 报 STALE_RESULT。
                addIds(rows, proposition.getEvidenceIds(), "PROPOSITION_EVIDENCE");
                addIds(rows, proposition.getSupportingFactIds(), "PROPOSITION_SUPPORT");
                addIds(rows, proposition.getAdverseFactIds(), "PROPOSITION_ADVERSE");
            });
        }
        if (doc.getOrganize().getElements() != null) {
            doc.getOrganize().getElements().forEach(
                    element -> addSourceRefs(rows, element == null ? null : element.getSourceRefs()));
        }
        if (doc.getAnalysisIssues() != null) {
            doc.getAnalysisIssues().forEach(issue -> addSourceRefs(rows, issue == null ? null : issue.getSourceRefs()));
        }
        if (doc.getIssueConclusions() != null) {
            doc.getIssueConclusions().forEach(
                    conclusion -> addSourceRefs(rows, conclusion == null ? null : conclusion.getSourceRefs()));
        }
        if (doc.getOrganize().getCaseFacts() != null) {
            for (var fact : doc.getOrganize().getCaseFacts()) {
                if (fact == null) {
                    continue;
                }
                add(rows, fact.getCaseFactId(), CanonicalEvidenceType.FACT.code(), "CASE_FACT",
                        "", "case fact", "VERIFIED", null);
                add(rows, fact.getFactId(), CanonicalEvidenceType.FACT.code(), "FACT_LEDGER",
                        "", "fact ledger", "VERIFIED", null);
                addIds(rows, fact.getEvidenceIds(), "CASE_FACT_EVIDENCE");
            }
        }
    }

    private static void addIds(List<EvidenceRef> rows, List<String> ids, String origin) {
        if (ids == null) {
            return;
        }
        for (String id : ids) {
            add(rows, id, CanonicalEvidenceType.FACT.code(), origin, "", origin, "VERIFIED", null);
        }
    }

    private static void addSourceRefs(List<EvidenceRef> rows, List<SourceRef> refs) {
        if (refs == null) return;
        for (SourceRef ref : refs) {
            if (ref == null) continue;
            String locator = locator(ref);
            String displayName = StringUtils.hasText(ref.fileName()) ? ref.fileName() : "canonical fact source";
            for (String id : new String[] {ref.factId(), ref.refId(), ref.attachmentId()}) {
                add(rows, id, CanonicalEvidenceType.FACT.code(), "CANONICAL_LEDGER", locator, displayName, "VERIFIED", null);
            }
        }
    }

    private static String locator(SourceRef ref) {
        if (!StringUtils.hasText(ref.fileName())) return "";
        if (ref.pageFrom() == null) return ref.fileName();
        String pages = String.valueOf(ref.pageFrom());
        if (ref.pageTo() != null && !ref.pageTo().equals(ref.pageFrom())) pages += "-" + ref.pageTo();
        return ref.fileName() + ":p." + pages;
    }

    private static Set<String> citableStatuteKeys(List<StatuteResolutionTask> tasks) {
        Set<String> keys = new HashSet<>();
        if (tasks == null) return keys;
        for (StatuteResolutionTask task : tasks) {
            if (task == null) continue;
            if (isCitableStatuteState(task.getState()) || isCitableStatuteState(task.getCitationState())) {
                keys.add(key(task.getLawName(), task.getArticleNo()));
                if (StringUtils.hasText(task.getCandidateHitId())) keys.add(task.getCandidateHitId());
            }
        }
        return keys;
    }

    private static void addStatuteHits(List<EvidenceRef> rows, List<DocumentPanelItem> hits, Set<String> citableKeys) {
        if (hits == null) return;
        for (DocumentPanelItem hit : hits) {
            if (hit == null) continue;
            boolean citable = citableKeys.contains(key(hit.getName(), hit.getArticleNo()))
                    || (StringUtils.hasText(hit.getRetrievalHitId()) && citableKeys.contains(hit.getRetrievalHitId()));
            // 无任务表时保持兼容：有正文的精确条文视为可引用（测试夹具）。
            if (citableKeys.isEmpty() && StringUtils.hasText(hit.getContent()) && StringUtils.hasText(hit.getArticleNo())) {
                citable = true;
            }
            if (citable) {
                add(rows, hit.getRetrievalHitId(), CanonicalEvidenceType.STATUTE.code(), "MCP", hit.getArticleNo(),
                        StringUtils.hasText(hit.getName()) ? hit.getName() : hit.getTitle(),
                        "SNAPSHOT_FROZEN", "SNAPSHOT_FROZEN");
            } else {
                add(rows, hit.getRetrievalHitId(), CanonicalEvidenceType.STATUTE.code(), "MCP", hit.getArticleNo(),
                        StringUtils.hasText(hit.getName()) ? hit.getName() : hit.getTitle(),
                        "PENDING_VERIFY", "CONTENT_RESOLVED");
            }
        }
    }

    private static void addHits(List<EvidenceRef> rows, List<DocumentPanelItem> hits, String type) {
        if (hits == null) return;
        for (DocumentPanelItem hit : hits) if (hit != null) {
            add(rows, hit.getRetrievalHitId(), type, "MCP", hit.getArticleNo(),
                    StringUtils.hasText(hit.getName()) ? hit.getName() : hit.getTitle(), "VERIFIED", null);
        }
    }

    private static void add(List<EvidenceRef> rows, String id, String type, String origin, String locator,
            String name, String status, String resolutionState) {
        if (!StringUtils.hasText(id) || rows.stream().anyMatch(v -> id.equals(v.getEvidenceId()))) return;
        EvidenceRef ref = new EvidenceRef();
        ref.setEvidenceId(id);
        ref.setType(type);
        ref.setOrigin(origin);
        ref.setLocator(locator);
        ref.setDisplayName(name);
        ref.setStatus(status);
        ref.setResolutionState(resolutionState);
        if (CanonicalEvidenceType.STATUTE.code().equals(type) && isCitableStatuteState(status)) {
            ref.setUsableFor(List.of("P07", "P08", "P09", "P10"));
        } else if (CanonicalEvidenceType.STATUTE.code().equals(type)) {
            ref.setProhibitedFor(List.of("P07"));
        } else if (CanonicalEvidenceType.CASE.code().equals(type)) {
            ref.setUsableFor(List.of("P06", "P07", "P08", "P10"));
        } else {
            ref.setUsableFor(List.of("P06", "P08", "P09", "P10"));
        }
        rows.add(ref);
    }

    /** 兼容旧 CITABLE_FOR_P07 与新 SNAPSHOT_FROZEN。 */
    static boolean isCitableStatuteState(String state) {
        return "SNAPSHOT_FROZEN".equals(state) || "CITABLE_FOR_P07".equals(state);
    }

    private static String key(String lawName, String articleNo) {
        return (lawName == null ? "" : lawName.trim()) + "|" + (articleNo == null ? "" : articleNo.trim());
    }
}
