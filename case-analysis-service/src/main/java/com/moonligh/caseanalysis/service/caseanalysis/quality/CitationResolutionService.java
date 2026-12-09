package com.moonligh.caseanalysis.service.caseanalysis.quality;

import com.moonligh.caseanalysis.domain.caseanalysis.model.CaseAnalysisResults;
import com.moonligh.caseanalysis.domain.caseanalysis.model.CaseGuardIssue;
import com.moonligh.caseanalysis.domain.caseanalysis.model.CaseGuardResult;
import com.moonligh.caseanalysis.domain.document.res.DocumentPanelItem;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

/**
 * 单一引用解析入口：过滤未绑定本次检索 hitId 的结构化引用，并重算派生字段。
 */
@Component
public class CitationResolutionService {

    public record Resolution(
            int removedStatuteCount,
            int removedJudgmentCaseCount,
            int removedLawCaseCount,
            int keptStatuteCount,
            int keptJudgmentCaseCount,
            int keptLawCaseCount) {

        public int removedCaseCount() {
            return removedJudgmentCaseCount + removedLawCaseCount;
        }

        public boolean hadRemovals() {
            return removedStatuteCount > 0 || removedCaseCount() > 0;
        }
    }

    public Resolution resolve(
            CaseAnalysisResults results,
            List<DocumentPanelItem> statuteHits,
            List<DocumentPanelItem> caseHits,
            CaseGuardResult guard) {
        return filterHits(results, statuteHits, caseHits, guard, true);
    }

    /** 成果 join 后立即裁剪至命中集，不写入 guard issue。 */
    public Resolution trimToHits(
            CaseAnalysisResults results,
            List<DocumentPanelItem> statuteHits,
            List<DocumentPanelItem> caseHits) {
        return filterHits(results, statuteHits, caseHits, null, false);
    }

    private Resolution filterHits(
            CaseAnalysisResults results,
            List<DocumentPanelItem> statuteHits,
            List<DocumentPanelItem> caseHits,
            CaseGuardResult guard,
            boolean emitBlocks) {
        if (results == null) {
            return new Resolution(0, 0, 0, 0, 0, 0);
        }
        int removedStatutes = 0;
        int removedLawCases = 0;
        int keptStatutes = 0;
        int keptLawCases = 0;
        int removedJudgmentCases = 0;
        int keptJudgmentCases = 0;

        if (results.getLawApply() != null) {
            List<Map<String, Object>> keptStatuteRows = new ArrayList<>();
            if (results.getLawApply().getStatutes() != null) {
                for (Map<String, Object> row : results.getLawApply().getStatutes()) {
                    DocumentPanelItem hit = matchingStatuteHit(row, statuteHits);
                    if (hit != null) {
                        keptStatuteRows.add(overwriteStatuteFromHit(row, hit));
                    } else {
                        removedStatutes++;
                    }
                }
            }
            results.getLawApply().setStatutes(keptStatuteRows);
            keptStatutes = keptStatuteRows.size();

            List<Map<String, Object>> keptCaseRows = new ArrayList<>();
            if (results.getLawApply().getCases() != null) {
                for (Map<String, Object> row : results.getLawApply().getCases()) {
                    DocumentPanelItem hit = matchingHit(row, caseHits);
                    if (hit != null) {
                        keptCaseRows.add(overwriteCaseFromHit(row, hit));
                    } else {
                        removedLawCases++;
                    }
                }
            }
            results.getLawApply().setCases(keptCaseRows);
            keptLawCases = keptCaseRows.size();

            if (removedStatutes > 0 || removedLawCases > 0) {
                if (emitBlocks && guard != null) {
                    P11GuardStatus.addBlock(
                            guard,
                            "CITATION_UNRESOLVED",
                            "lawApply",
                            "lawApply",
                            "存在未绑定本次检索 hitId 或具体条文的法规/案例，已剔除",
                            "请重新检索并生成带具体条文的法律适用");
                }
            }
        }

        if (results.getJudgment() != null && results.getJudgment().getSimilarCases() != null) {
            List<Map<String, Object>> kept = new ArrayList<>();
            for (Map<String, Object> row : results.getJudgment().getSimilarCases()) {
                DocumentPanelItem hit = matchingHit(row, caseHits);
                if (hit != null) {
                    kept.add(overwriteCaseFromHit(row, hit));
                } else {
                    removedJudgmentCases++;
                }
            }
            results.getJudgment().setSimilarCases(kept);
            keptJudgmentCases = kept.size();
            if (removedJudgmentCases > 0) {
                if (emitBlocks && guard != null) {
                    P11GuardStatus.addBlock(
                            guard,
                            "CITATION_UNRESOLVED",
                            "judgment.similarCases",
                            "judgment",
                            "裁判预测类案未绑定本次检索 hitId，已剔除",
                            "请重新生成裁判预测");
                }
            }
        }

        scrubOpinion(results.getOpinion());
        int removedSourceIds = filterRootSourceIds(results, statuteHits, caseHits);
        if (removedSourceIds > 0 && emitBlocks && guard != null) {
            // 根 sourceIds 仅为旁路索引；结构化行剔除已走上方 CITATION_UNRESOLVED BLOCK。
            // 纯索引 scrub：记 WARN，由 PublishEligibilityPolicy / FinalQuality 阻断发布；
            // 不在此升级 BLOCK，避免触发无复评路径的自动 repair 把成果拖回非终态。
            addWarn(
                    guard,
                    "CITATION_SCRUBBED",
                    "results.sourceIds",
                    "results",
                    "已剔除 " + removedSourceIds + " 条未命中本次检索的法规/案例 sourceIds（旁路索引已净化；发布仍须 FINAL>=85）",
                    "请仅引用本次检索命中法规与案例；质量未达标时由发布门禁阻断");
        }
        Resolution resolution = new Resolution(
                removedStatutes,
                removedJudgmentCases,
                removedLawCases,
                keptStatutes,
                keptJudgmentCases,
                keptLawCases);
        ResultDerivedFieldsRebuilder.rebuildAfterCitationFilter(results, caseHits, statuteHits, resolution, emitBlocks ? guard : null);
        return resolution;
    }

    private static void scrubOpinion(CaseAnalysisResults.OpinionBlock opinion) {
        if (opinion == null || opinion.getSections() == null) {
            return;
        }
        for (Map<String, Object> section : opinion.getSections()) {
            if (section == null) {
                continue;
            }
            for (String key : List.of("body", "content")) {
                Object v = section.get(key);
                if (v instanceof String s) {
                    section.put(key, ContractDomainTextSanitizer.scrub(s, false));
                }
            }
        }
    }

    private static int filterSourceIds(
            List<String> sourceIds,
            List<DocumentPanelItem> statuteHits,
            List<DocumentPanelItem> caseHits) {
        if (sourceIds == null || sourceIds.isEmpty()) {
            return 0;
        }
        List<String> kept = new ArrayList<>();
        int removed = 0;
        for (String raw : new ArrayList<>(sourceIds)) {
            if (!StringUtils.hasText(raw)) {
                continue;
            }
            String id = raw.trim();
            if (isMaterialSourceId(id)) {
                kept.add(id);
                continue;
            }
            // P06/P07/P08 根 sourceIds 只允许本次检索 hitId；法规名/案号一律剔除。
            if (matchesAnyRetrievalHitId(id, statuteHits) || matchesAnyRetrievalHitId(id, caseHits)) {
                kept.add(id);
            } else {
                removed++;
            }
        }
        try {
            sourceIds.clear();
            sourceIds.addAll(kept);
        } catch (UnsupportedOperationException immutable) {
            // List.of / unmodifiable：调用方应改用可变列表；此处尽力写回无。
            throw new IllegalStateException("sourceIds 必须是可变 List，才能剔除检索外引用", immutable);
        }
        return removed;
    }

    private static int filterRootSourceIds(
            CaseAnalysisResults results,
            List<DocumentPanelItem> statuteHits,
            List<DocumentPanelItem> caseHits) {
        int removed = 0;
        if (results.getJudgment() != null) {
            removed += replaceSourceIds(results.getJudgment()::getSourceIds, results.getJudgment()::setSourceIds,
                    statuteHits, caseHits);
        }
        if (results.getLawApply() != null) {
            removed += replaceSourceIds(results.getLawApply()::getSourceIds, results.getLawApply()::setSourceIds,
                    statuteHits, caseHits);
        }
        if (results.getOpinion() != null) {
            removed += replaceSourceIds(results.getOpinion()::getSourceIds, results.getOpinion()::setSourceIds,
                    statuteHits, caseHits);
        }
        if (results.getEvidence() != null) {
            removed += replaceSourceIds(results.getEvidence()::getSourceIds, results.getEvidence()::setSourceIds,
                    statuteHits, caseHits);
        }
        if (results.getExtend() != null) {
            removed += replaceSourceIds(results.getExtend()::getSourceIds, results.getExtend()::setSourceIds,
                    statuteHits, caseHits);
        }
        return removed;
    }

    private static int replaceSourceIds(
            java.util.function.Supplier<List<String>> getter,
            java.util.function.Consumer<List<String>> setter,
            List<DocumentPanelItem> statuteHits,
            List<DocumentPanelItem> caseHits) {
        List<String> current = getter.get();
        if (current == null || current.isEmpty()) {
            return 0;
        }
        List<String> mutable = new ArrayList<>(current);
        int removed = filterSourceIds(mutable, statuteHits, caseHits);
        setter.accept(mutable);
        return removed;
    }

    /** 结构化法规/案例行必须携带本次检索 retrievalHitId，禁止仅靠名称/案号放行。 */
    static boolean hasMatchingRetrievalHitId(Map<String, Object> row, List<DocumentPanelItem> hits) {
        if (row == null || hits == null || hits.isEmpty()) {
            return false;
        }
        Object raw = row.get("retrievalHitId");
        if (raw == null || !StringUtils.hasText(String.valueOf(raw))) {
            return false;
        }
        return matchesAnyRetrievalHitId(String.valueOf(raw).trim(), hits);
    }

    /**
     * 法规行只认本次已验证 hitId；条号/标题/正文一律从卡片回填，禁止用模型自补全文做匹配。
     */
    static boolean hasMatchingStatuteArticle(Map<String, Object> row, List<DocumentPanelItem> hits) {
        return matchingStatuteHit(row, hits) != null;
    }

    static DocumentPanelItem matchingStatuteHit(Map<String, Object> row, List<DocumentPanelItem> hits) {
        DocumentPanelItem hit = matchingHit(row, hits);
        if (hit == null || !StringUtils.hasText(hit.getArticleNo())) {
            return null;
        }
        return hit;
    }

    static DocumentPanelItem matchingHit(Map<String, Object> row, List<DocumentPanelItem> hits) {
        if (!hasMatchingRetrievalHitId(row, hits) || hits == null) {
            return null;
        }
        String hitId = firstText(row, "retrievalHitId", "sourceId");
        for (DocumentPanelItem hit : hits) {
            if (hit != null && hitId.equals(hit.getRetrievalHitId())) {
                return hit;
            }
        }
        return null;
    }

    static Map<String, Object> overwriteStatuteFromHit(Map<String, Object> row, DocumentPanelItem hit) {
        Map<String, Object> copy = row == null ? new java.util.LinkedHashMap<>() : new java.util.LinkedHashMap<>(row);
        if (hit == null) {
            return copy;
        }
        putIfText(copy, "retrievalHitId", hit.getRetrievalHitId());
        putIfText(copy, "name", hit.getName());
        putIfText(copy, "articleNo", hit.getArticleNo());
        putIfText(copy, "articleTextLocator", hit.getArticleNo());
        putIfText(copy, "content", hit.getContent());
        putIfText(copy, "effectiveness", firstNonBlank(hit.getTimeliness(), hit.getEffectiveness()));
        return copy;
    }

    static Map<String, Object> overwriteCaseFromHit(Map<String, Object> row, DocumentPanelItem hit) {
        Map<String, Object> copy = row == null ? new java.util.LinkedHashMap<>() : new java.util.LinkedHashMap<>(row);
        if (hit == null) {
            return copy;
        }
        putIfText(copy, "retrievalHitId", hit.getRetrievalHitId());
        putIfText(copy, "title", hit.getTitle());
        putIfText(copy, "caseNo", hit.getCaseNo());
        putIfText(copy, "court", hit.getCourt());
        putIfText(copy, "date", firstNonBlank(hit.getDecisionDate(), hit.getIssueDate()));
        return copy;
    }

    private static void putIfText(Map<String, Object> row, String key, String value) {
        if (StringUtils.hasText(value)) {
            row.put(key, value.trim());
        }
    }

    private static String firstNonBlank(String a, String b) {
        if (StringUtils.hasText(a)) {
            return a.trim();
        }
        if (StringUtils.hasText(b)) {
            return b.trim();
        }
        return "";
    }

    private static String firstText(Map<String, Object> row, String... keys) {
        for (String key : keys) {
            Object value = row.get(key);
            if (value != null && StringUtils.hasText(String.valueOf(value))) return String.valueOf(value).trim();
        }
        return "";
    }

    private static boolean matchesAnyRetrievalHitId(String id, List<DocumentPanelItem> hits) {
        if (!StringUtils.hasText(id) || hits == null) {
            return false;
        }
        for (DocumentPanelItem hit : hits) {
            if (hit != null && id.equals(hit.getRetrievalHitId())) {
                return true;
            }
        }
        return false;
    }

    private static boolean isMaterialSourceId(String id) {
        String lower = id.toLowerCase();
        return lower.startsWith("evidence:")
                || lower.startsWith("fact-")
                || lower.startsWith("attachment:")
                || id.contains(".pdf")
                || id.contains(".xlsx")
                || id.contains(".docx")
                || id.contains("：p.")
                || id.contains(":p.");
    }

    private static void addWarn(
            CaseGuardResult guard,
            String code,
            String fieldPath,
            String module,
            String message,
            String reRunHint) {
        if (guard.getIssueItems() == null) {
            guard.setIssueItems(new ArrayList<>());
        }
        if (guard.getIssues() == null) {
            guard.setIssues(new ArrayList<>());
        }
        CaseGuardIssue issue = new CaseGuardIssue(code, "WARN", fieldPath, message);
        issue.setModule(module);
        issue.setReRunHint(reRunHint);
        guard.getIssueItems().add(issue);
        if (StringUtils.hasText(message) && !guard.getIssues().contains(message)) {
            guard.getIssues().add(message);
        }
        P11GuardStatus.apply(guard);
    }
}
