package com.moonligh.caseanalysis.service.caseanalysis.projection;

import com.moonligh.caseanalysis.domain.caseanalysis.ledger.AnalysisIssue;
import com.moonligh.caseanalysis.domain.caseanalysis.ledger.IssueConclusion;
import com.moonligh.caseanalysis.domain.caseanalysis.model.SourceRef;
import com.moonligh.caseanalysis.domain.caseanalysis.model.SourceRefType;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.springframework.util.StringUtils;

final class ProjectionSupport {
    private ProjectionSupport() {}

    static List<String> issueIds(IssueConclusionProjectionContext context) {
        return context.getIssueConclusions().stream().map(IssueConclusion::getIssueId).distinct().toList();
    }

    static List<String> canonicalIds(IssueConclusionProjectionContext context) {
        Set<String> ids = new LinkedHashSet<>(issueIds(context));
        context.getElements().forEach(row -> ids.add(row.getElementId()));
        context.getPropositions().forEach(row -> ids.add(row.getPropositionId()));
        context.getVerifiedAuthorityRefs().forEach(row -> ids.add(row.getRetrievalHitId()));
        return List.copyOf(ids);
    }

    static List<SourceRef> sourceRefs(IssueConclusionProjectionContext context) {
        Map<String, SourceRef> refs = new LinkedHashMap<>();
        context.getIssueConclusions().forEach(row -> addRefs(refs, row.getSourceRefs()));
        context.getIssues().forEach(row -> addRefs(refs, row.getSourceRefs()));
        context.getElements().forEach(row -> addRefs(refs, row.getSourceRefs()));
        context.getPropositions().forEach(row -> addRefs(refs, row.getSourceRefs()));
        context.getVerifiedAuthorityRefs().forEach(row -> addRefs(refs, row.getSourceRefs()));
        if (refs.isEmpty()) {
            for (String issueId : issueIds(context)) {
                addRefs(refs, List.of(upstreamObject(issueId)));
            }
        }
        return new ArrayList<>(refs.values());
    }

    static List<String> sourceIds(List<SourceRef> refs) {
        LinkedHashSet<String> ids = new LinkedHashSet<>();
        if (refs == null) {
            return List.of();
        }
        for (SourceRef ref : refs) {
            if (ref == null) {
                continue;
            }
            if (StringUtils.hasText(ref.refId())) {
                ids.add(ref.refId());
            } else if (StringUtils.hasText(ref.factId())) {
                ids.add(ref.factId());
            } else if (StringUtils.hasText(ref.attachmentId())) {
                ids.add(ref.attachmentId());
            }
        }
        return List.copyOf(ids);
    }

    static Map<String, Object> row(
            IssueConclusionProjectionContext context, IssueConclusion conclusion) {
        Map<String, Object> row = new LinkedHashMap<>();
        row.put("sessionId", context.getSessionId());
        row.put("issueRevision", context.getIssueRevision());
        row.put("issueId", conclusion.getIssueId());
        row.put("canonicalIds", canonicalIdsForIssue(context, conclusion));
        List<SourceRef> refs = IssueConclusionProjectionContext.safeRefs(conclusion.getSourceRefs());
        if (refs.isEmpty()) {
            refs = inheritSourceRefs(context, conclusion);
        }
        if (refs.isEmpty()) {
            refs = List.of(upstreamObject(conclusion.getIssueId()));
        }
        row.put("sourceRefs", refs);
        return row;
    }

    static List<SourceRef> ensureRefs(List<SourceRef> refs, String fallbackCanonicalId) {
        List<SourceRef> safe = IssueConclusionProjectionContext.safeRefs(refs);
        if (!safe.isEmpty() || !StringUtils.hasText(fallbackCanonicalId)) {
            return safe;
        }
        return List.of(upstreamObject(fallbackCanonicalId));
    }

    static SourceRef upstreamObject(String canonicalId) {
        return new SourceRef(
                null, null, null, null, canonicalId, null, null,
                SourceRefType.UPSTREAM_OBJECT, canonicalId);
    }

    /** 争点结论缺 sourceRefs 时，从关联 issue/要素/命题继承，避免 P11 SOURCE_MISSING 空挂。 */
    private static List<SourceRef> inheritSourceRefs(
            IssueConclusionProjectionContext context, IssueConclusion conclusion) {
        Map<String, SourceRef> refs = new LinkedHashMap<>();
        context.getIssues().stream()
                .filter(issue -> conclusion.getIssueId().equals(issue.getIssueId()))
                .forEach(issue -> addRefs(refs, issue.getSourceRefs()));
        Set<String> elementIds = new LinkedHashSet<>();
        elementIds.addAll(safeList(conclusion.getSupportingElementIds()));
        elementIds.addAll(safeList(conclusion.getAdverseElementIds()));
        elementIds.addAll(safeList(conclusion.getUnknownElementIds()));
        context.getElements().stream()
                .filter(element -> elementIds.contains(element.getElementId()))
                .forEach(element -> {
                    addRefs(refs, element.getSourceRefs());
                    Set<String> propositionIds = new LinkedHashSet<>(safeList(element.getPropositionIds()));
                    context.getPropositions().stream()
                            .filter(proposition -> propositionIds.contains(proposition.getPropositionId()))
                            .forEach(proposition -> addRefs(refs, proposition.getSourceRefs()));
                });
        return new ArrayList<>(refs.values());
    }

    private static List<String> safeList(List<String> values) {
        return values == null ? List.of() : values;
    }

    static String issueTitle(IssueConclusionProjectionContext context, String issueId) {
        return context.getIssues().stream()
                .filter(issue -> issueId.equals(issue.getIssueId()))
                .map(AnalysisIssue::getTitle)
                .filter(java.util.Objects::nonNull)
                .findFirst()
                .orElse(issueId);
    }

    private static List<String> canonicalIdsForIssue(
            IssueConclusionProjectionContext context, IssueConclusion conclusion) {
        Set<String> ids = new LinkedHashSet<>();
        ids.add(conclusion.getIssueId());
        ids.addAll(conclusion.getSupportingElementIds());
        ids.addAll(conclusion.getAdverseElementIds());
        ids.addAll(conclusion.getUnknownElementIds());
        ids.addAll(conclusion.getAuthorityRefs());
        ids.addAll(conclusion.getCounterAuthorityRefs());
        Set<String> elementIds = new LinkedHashSet<>(ids);
        context.getElements().stream()
                .filter(element -> elementIds.contains(element.getElementId()))
                .forEach(element -> ids.addAll(element.getPropositionIds()));
        return List.copyOf(ids);
    }

    private static void addRefs(Map<String, SourceRef> out, List<SourceRef> refs) {
        for (SourceRef ref : IssueConclusionProjectionContext.safeRefs(refs)) {
            String key = String.valueOf(ref.type()) + ":" + String.valueOf(ref.refId()) + ":"
                    + String.valueOf(ref.attachmentId()) + ":" + String.valueOf(ref.pageFrom());
            out.putIfAbsent(key, ref);
        }
    }
}
