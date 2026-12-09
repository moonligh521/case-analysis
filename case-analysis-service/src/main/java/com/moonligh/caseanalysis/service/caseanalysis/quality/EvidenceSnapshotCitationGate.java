package com.moonligh.caseanalysis.service.caseanalysis.quality;

import com.moonligh.caseanalysis.domain.caseanalysis.model.CaseAnalysisResults;
import com.moonligh.caseanalysis.domain.caseanalysis.model.EvidenceSnapshot;
import com.moonligh.caseanalysis.service.caseanalysis.pipeline.CaseAnalysisContext;
import com.moonligh.caseanalysis.service.caseanalysis.retrieval.RetrievalHitLifecycle;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

/**
 * 成果保存前引用门禁：裁剪至本次检索命中，并登记 CONSUMED(tab)。
 * 不在此阶段写 BLOCK；P11 enforce / ResultEvidenceBinder 再终检。
 */
@Component
@RequiredArgsConstructor
public class EvidenceSnapshotCitationGate {

    public record CitationValidationResult(
            boolean valid,
            List<String> unknownReferences,
            List<String> resolvedSourceIds,
            List<String> affectedPaths) {}

    private final CitationExactHitGate citationExactHitGate;

    public CitationValidationResult validateAndTrim(CaseAnalysisContext ctx, String tabCode) {
        if (ctx == null || ctx.getResults() == null) {
            return new CitationValidationResult(true, List.of(), List.of(), List.of());
        }
        CaseAnalysisResults results = ctx.getResults();
        Set<String> beforeIds = collectSourceIds(results);
        CitationResolutionService.Resolution resolution =
                citationExactHitGate.trimToHits(results, ctx.getStatuteHits(), ctx.getCaseHits());
        List<String> caseScrubs =
                ResultEvidenceBinder.scrubUnverifiedCaseNumbers(results, ctx.getCaseHits());
        Set<String> afterIds = collectSourceIds(results);
        List<String> unknown = new ArrayList<>();
        for (String id : beforeIds) {
            if (!afterIds.contains(id)) {
                unknown.add(id);
            }
        }
        List<String> paths = new ArrayList<>();
        if (resolution.removedStatuteCount() > 0) {
            paths.add("lawApply.statutes");
        }
        if (resolution.removedLawCaseCount() > 0) {
            paths.add("lawApply.cases");
        }
        if (resolution.removedJudgmentCaseCount() > 0) {
            paths.add("judgment.similarCases");
        }
        if (!unknown.isEmpty()) {
            paths.add("results.sourceIds");
        }
        paths.addAll(caseScrubs);
        markConsumed(ctx, tabCode, new ArrayList<>(afterIds));
        stampSnapshotFrozen(ctx);
        // trim+scrub 后允许落库；P11 再终检。案号已净化则不应再触发 SNAPSHOT_REFERENCE BLOCK。
        return new CitationValidationResult(true, List.copyOf(unknown), List.copyOf(afterIds), List.copyOf(paths));
    }

    private static void stampSnapshotFrozen(CaseAnalysisContext ctx) {
        if (ctx == null || ctx.getDoc() == null) {
            return;
        }
        EvidenceSnapshot snapshot = ctx.getDoc().getEvidenceSnapshot();
        if (snapshot == null || snapshot.getEvidence() == null) {
            return;
        }
        for (var ref : snapshot.getEvidence()) {
            if (ref == null || !StringUtils.hasText(ref.getEvidenceId())) {
                continue;
            }
            if (!StringUtils.hasText(ref.getStatus())
                    || "RETRIEVED".equals(ref.getStatus())
                    || "VERIFIED".equals(ref.getStatus())) {
                ref.setStatus(RetrievalHitLifecycle.SNAPSHOT_FROZEN.name());
            }
        }
    }

    @SuppressWarnings("unchecked")
    private static void markConsumed(CaseAnalysisContext ctx, String tabCode, List<String> sourceIds) {
        if (ctx == null || ctx.getDoc() == null || sourceIds == null || sourceIds.isEmpty()) {
            return;
        }
        var doc = ctx.getDoc();
        Map<String, Object> meta = doc.getSpecialResearchMeta() == null
                ? new LinkedHashMap<>()
                : new LinkedHashMap<>(doc.getSpecialResearchMeta());
        Map<String, Object> consumed = meta.get("consumedByTabs") instanceof Map<?, ?> m
                ? new LinkedHashMap<>((Map<String, Object>) m)
                : new LinkedHashMap<>();
        for (String id : sourceIds) {
            if (!StringUtils.hasText(id)) {
                continue;
            }
            List<String> tabs = consumed.get(id) instanceof List<?> l
                    ? new ArrayList<>((List<String>) l)
                    : new ArrayList<>();
            if (StringUtils.hasText(tabCode) && !tabs.contains(tabCode)) {
                tabs.add(tabCode);
            }
            consumed.put(id, tabs);
            consumed.put(id + ":lifecycle", RetrievalHitLifecycle.CONSUMED.name());
        }
        meta.put("consumedByTabs", consumed);
        doc.setSpecialResearchMeta(meta);
        if (doc.getRetrievalClosures() != null && StringUtils.hasText(tabCode)) {
            for (var closure : doc.getRetrievalClosures()) {
                if (closure == null || closure.getCandidateHitIds() == null) {
                    continue;
                }
                boolean consumedClosure = closure.getCandidateHitIds().stream()
                        .filter(StringUtils::hasText)
                        .anyMatch(sourceIds::contains);
                if (!consumedClosure) {
                    continue;
                }
                List<String> usedBy = closure.getUsedBy() == null
                        ? new ArrayList<>() : new ArrayList<>(closure.getUsedBy());
                if (!usedBy.contains(tabCode)) {
                    usedBy.add(tabCode);
                }
                closure.setUsedBy(usedBy);
                closure.setLifecycleStatus(RetrievalHitLifecycle.CONSUMED_BY_TAB.name());
            }
        }
        EvidenceSnapshot snapshot = doc.getEvidenceSnapshot();
        if (snapshot != null && snapshot.getEvidence() != null) {
            for (var ref : snapshot.getEvidence()) {
                if (ref == null || !StringUtils.hasText(ref.getEvidenceId())) {
                    continue;
                }
                if (sourceIds.contains(ref.getEvidenceId().trim())) {
                    ref.setStatus(RetrievalHitLifecycle.CONSUMED.name());
                }
            }
        }
    }

    private static Set<String> collectSourceIds(CaseAnalysisResults results) {
        Set<String> out = new LinkedHashSet<>();
        if (results == null) {
            return out;
        }
        addAll(out, results.getJudgment() == null ? null : results.getJudgment().getSourceIds());
        addAll(out, results.getLawApply() == null ? null : results.getLawApply().getSourceIds());
        addAll(out, results.getOpinion() == null ? null : results.getOpinion().getSourceIds());
        addAll(out, results.getEvidence() == null ? null : results.getEvidence().getSourceIds());
        addAll(out, results.getExtend() == null ? null : results.getExtend().getSourceIds());
        return out;
    }

    private static void addAll(Set<String> out, List<String> ids) {
        if (ids == null) {
            return;
        }
        for (String id : ids) {
            if (StringUtils.hasText(id)) {
                out.add(id.trim());
            }
        }
    }
}
