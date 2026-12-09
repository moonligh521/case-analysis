package com.moonligh.caseanalysis.service.caseanalysis.quality;

import com.moonligh.caseanalysis.domain.caseanalysis.model.CaseAnalysisResults;
import com.moonligh.caseanalysis.domain.caseanalysis.model.CaseGuardIssue;
import com.moonligh.caseanalysis.domain.caseanalysis.model.CaseGuardResult;
import com.moonligh.caseanalysis.domain.caseanalysis.model.CaseOrganizeSnapshot;
import com.moonligh.caseanalysis.domain.caseanalysis.model.ContractPaymentPhase;
import com.moonligh.caseanalysis.domain.caseanalysis.model.EvidenceRef;
import com.moonligh.caseanalysis.domain.caseanalysis.model.EvidenceSnapshot;
import com.moonligh.caseanalysis.domain.document.res.DocumentPanelItem;
import com.moonligh.caseanalysis.infra.caseanalysis.CaseAnalysisSessionDocument;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

/**
 * 当模型漏填 sourceIds 但内容可由 organize/付款期次唯一映射时补齐；否则留给 ToolEvidence gate BLOCK。
 */
@Component
public class SourceIdBackfiller {

    public void backfill(CaseAnalysisResults results, CaseOrganizeSnapshot organize) {
        backfill(results, organize, null);
    }

    public void backfill(CaseAnalysisResults results, CaseOrganizeSnapshot organize, CaseGuardResult guard) {
        backfill(results, organize, guard, List.of(), List.of());
    }

    /** 检索来源必须使用本轮真实 hit id，禁止回填不可审计的 synthetic retrieval id。 */
    public void backfill(
            CaseAnalysisResults results,
            CaseOrganizeSnapshot organize,
            CaseGuardResult guard,
            List<DocumentPanelItem> statuteHits,
            List<DocumentPanelItem> caseHits) {
        backfill(results, organize, guard, statuteHits, caseHits, null);
    }

    /** snapshot 非空时，法条 sourceId 仅允许快照白名单内的 CITABLE 证据。 */
    public void backfill(
            CaseAnalysisResults results,
            CaseOrganizeSnapshot organize,
            CaseGuardResult guard,
            List<DocumentPanelItem> statuteHits,
            List<DocumentPanelItem> caseHits,
            EvidenceSnapshot snapshot) {
        backfill(results, organize, guard, statuteHits, caseHits, snapshot, null);
    }

    /** 确定性投影路径也必须回填：bind 会剥掉非快照 ID，需用本轮 catalog 补回可审计来源。 */
    public void backfill(
            CaseAnalysisResults results,
            CaseOrganizeSnapshot organize,
            CaseGuardResult guard,
            List<DocumentPanelItem> statuteHits,
            List<DocumentPanelItem> caseHits,
            EvidenceSnapshot snapshot,
            CaseAnalysisSessionDocument doc) {
        if (results == null) {
            return;
        }
        List<String> factIds = factIdsFromOrganize(organize);
        List<String> statuteSourceIds = filterStatuteIds(hitIds(statuteHits), snapshot);
        List<String> caseSourceIds = hitIds(caseHits);
        List<String> catalogIds = doc == null
                ? List.of()
                : new ArrayList<>(AllowedSourceIdCatalog.from(doc, statuteHits, caseHits, null));
        List<String> opinionFill = firstNonEmpty(factIds, catalogIds);
        List<String> evidenceFill = firstNonEmpty(factIds, catalogIds);
        List<String> extendFill = firstNonEmpty(factIds, catalogIds);
        List<String> judgmentFill = firstNonEmpty(
                caseSourceIds.isEmpty() ? factIds : caseSourceIds, catalogIds);
        List<String> lawFill = firstNonEmpty(
                statuteSourceIds.isEmpty() ? factIds : statuteSourceIds, catalogIds);
        if (!judgmentFill.isEmpty() || !lawFill.isEmpty() || !opinionFill.isEmpty()) {
            backfillBlock(results.getJudgment(), judgmentFill);
            backfillBlock(results.getLawApply(), lawFill);
            backfillBlock(results.getOpinion(), opinionFill);
            backfillBlock(results.getEvidence(), evidenceFill);
            backfillBlock(results.getExtend(), extendFill);
        }
        if (guard != null) {
            List<String> traceableIds = new ArrayList<>(factIds);
            traceableIds.addAll(statuteSourceIds);
            traceableIds.addAll(caseSourceIds);
            traceableIds.addAll(catalogIds);
            enforceMissingTrace(results, traceableIds, guard);
        }
    }

    private static List<String> firstNonEmpty(List<String> preferred, List<String> fallback) {
        if (preferred != null && !preferred.isEmpty()) {
            return preferred;
        }
        return fallback == null ? List.of() : fallback;
    }

    private static List<String> factIdsFromOrganize(CaseOrganizeSnapshot organize) {
        Set<String> ids = new LinkedHashSet<>();
        if (organize == null || organize.getPaymentPhases() == null) {
            return List.of();
        }
        for (ContractPaymentPhase phase : organize.getPaymentPhases()) {
            if (phase == null || phase.getEvidenceFactIds() == null) {
                continue;
            }
            ids.addAll(phase.getEvidenceFactIds());
        }
        return new ArrayList<>(ids);
    }

    private static List<String> hitIds(List<DocumentPanelItem> hits) {
        if (hits == null) return List.of();
        List<String> ids = new ArrayList<>();
        for (DocumentPanelItem hit : hits) {
            if (hit != null && StringUtils.hasText(hit.getRetrievalHitId())) ids.add(hit.getRetrievalHitId());
        }
        return ids;
    }

    private static List<String> filterStatuteIds(List<String> statuteIds, EvidenceSnapshot snapshot) {
        if (snapshot == null || snapshot.getEvidence() == null || snapshot.getEvidence().isEmpty()) {
            return statuteIds;
        }
        Set<String> allowed = new LinkedHashSet<>();
        for (EvidenceRef ref : snapshot.getEvidence()) {
            if (ref == null || !StringUtils.hasText(ref.getEvidenceId())) continue;
            if ("STATUTE".equals(ref.getType())
                    && ("CITABLE_FOR_P07".equals(ref.getStatus()) || "SNAPSHOT_FROZEN".equals(ref.getStatus()))) {
                allowed.add(ref.getEvidenceId());
            }
        }
        if (allowed.isEmpty()) return List.of();
        List<String> filtered = new ArrayList<>();
        for (String id : statuteIds) {
            if (allowed.contains(id)) filtered.add(id);
        }
        return filtered;
    }

    private static void backfillBlock(Object block, List<String> factIds) {
        if (block == null) {
            return;
        }
        if (block instanceof CaseAnalysisResults.JudgmentBlock j) {
            if (empty(j.getSourceIds())) {
                j.setSourceIds(new ArrayList<>(factIds));
            }
        } else if (block instanceof CaseAnalysisResults.LawApplyBlock l) {
            if (empty(l.getSourceIds())) {
                l.setSourceIds(new ArrayList<>(factIds));
            }
        } else if (block instanceof CaseAnalysisResults.OpinionBlock o) {
            if (empty(o.getSourceIds())) {
                o.setSourceIds(new ArrayList<>(factIds));
            }
        } else if (block instanceof CaseAnalysisResults.EvidenceBlock e) {
            if (empty(e.getSourceIds())) {
                e.setSourceIds(new ArrayList<>(factIds));
            }
        } else if (block instanceof CaseAnalysisResults.ExtendBlock x) {
            if (empty(x.getSourceIds())) {
                x.setSourceIds(new ArrayList<>(factIds));
            }
        }
    }

    private static void enforceMissingTrace(
            CaseAnalysisResults results, List<String> mappedFactIds, CaseGuardResult guard) {
        if (mappedFactIds != null && !mappedFactIds.isEmpty()) {
            return;
        }
        checkBlock(guard, "judgment", results.getJudgment(), hasJudgmentContent(results.getJudgment()));
        checkBlock(guard, "lawApply", results.getLawApply(), hasLawApplyContent(results.getLawApply()));
        checkBlock(guard, "opinion", results.getOpinion(), hasOpinionContent(results.getOpinion()));
        checkBlock(guard, "evidence", results.getEvidence(), hasEvidenceContent(results.getEvidence()));
        checkBlock(guard, "extend", results.getExtend(), hasExtendContent(results.getExtend()));
    }

    private static void checkBlock(CaseGuardResult guard, String module, Object block, boolean hasContent) {
        if (!hasContent || block == null || !emptySourceIds(block)) {
            return;
        }
        if (guard.getIssueItems().stream().anyMatch(i -> "SOURCE_TRACE_MISSING".equals(i.getCode()))) {
            return;
        }
        guard.getIssueItems().add(new CaseGuardIssue(
                "SOURCE_TRACE_MISSING",
                "BLOCK",
                module + ".sourceIds",
                "成果缺少可审计 sourceIds，且无法从结构化材料唯一映射。",
                module,
                "补充 sourceIds 或重建 P03 材料事实后再生成"));
    }

    private static boolean emptySourceIds(Object block) {
        if (block instanceof CaseAnalysisResults.JudgmentBlock j) {
            return empty(j.getSourceIds());
        }
        if (block instanceof CaseAnalysisResults.LawApplyBlock l) {
            return empty(l.getSourceIds());
        }
        if (block instanceof CaseAnalysisResults.OpinionBlock o) {
            return empty(o.getSourceIds());
        }
        if (block instanceof CaseAnalysisResults.EvidenceBlock e) {
            return empty(e.getSourceIds());
        }
        if (block instanceof CaseAnalysisResults.ExtendBlock x) {
            return empty(x.getSourceIds());
        }
        return true;
    }

    private static boolean hasJudgmentContent(CaseAnalysisResults.JudgmentBlock j) {
        return j != null && ((j.getSimilarCases() != null && !j.getSimilarCases().isEmpty())
                || StringUtils.hasText(j.getNote()));
    }

    private static boolean hasLawApplyContent(CaseAnalysisResults.LawApplyBlock l) {
        return l != null && ((l.getStatutes() != null && !l.getStatutes().isEmpty())
                || (l.getCases() != null && !l.getCases().isEmpty()));
    }

    private static boolean hasOpinionContent(CaseAnalysisResults.OpinionBlock o) {
        return o != null && (StringUtils.hasText(o.getTitle())
                || (o.getSections() != null && !o.getSections().isEmpty()));
    }

    private static boolean hasEvidenceContent(CaseAnalysisResults.EvidenceBlock e) {
        return e != null && ((e.getExisting() != null && !e.getExisting().isEmpty())
                || (e.getToCollect() != null && !e.getToCollect().isEmpty()));
    }

    private static boolean hasExtendContent(CaseAnalysisResults.ExtendBlock x) {
        return x != null && ((x.getItems() != null && !x.getItems().isEmpty())
                || (x.getQuestions() != null && !x.getQuestions().isEmpty()));
    }

    private static boolean empty(List<String> ids) {
        return ids == null || ids.isEmpty();
    }
}
