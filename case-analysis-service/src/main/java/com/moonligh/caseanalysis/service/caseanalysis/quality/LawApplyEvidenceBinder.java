package com.moonligh.caseanalysis.service.caseanalysis.quality;

import com.moonligh.caseanalysis.domain.caseanalysis.model.CaseAnalysisResults;
import com.moonligh.caseanalysis.domain.document.res.DocumentPanelItem;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.springframework.util.StringUtils;

/** P07 的法规展示由服务端证据卡决定，模型只负责选择和论证。 */
public final class LawApplyEvidenceBinder {
    private LawApplyEvidenceBinder() {}

    public static void bind(CaseAnalysisResults.LawApplyBlock block, List<DocumentPanelItem> hits) {
        bind(block, hits, false);
    }

    public static void bind(
            CaseAnalysisResults.LawApplyBlock block,
            List<DocumentPanelItem> hits,
            boolean immutableProjection) {
        if (block == null) return;
        if (immutableProjection) return;
        List<DocumentPanelItem> allowed = LawApplyHitFilter.filterVerifiedStatutes(hits);
        if (allowed.isEmpty()) {
            if ((block.getStatutes() == null || block.getStatutes().isEmpty()) && !StringUtils.hasText(block.getEmptyHint())) {
                block.setEmptyHint("本次检索未命中可核验且可适用的具体条文");
            }
            return;
        }
        Map<String, DocumentPanelItem> byId = new LinkedHashMap<>();
        Map<String, DocumentPanelItem> byLawArticle = new LinkedHashMap<>();
        for (DocumentPanelItem hit : allowed) {
            if (hit == null) continue;
            if (StringUtils.hasText(hit.getRetrievalHitId())) byId.put(hit.getRetrievalHitId(), hit);
            byLawArticle.put(key(hit.getName(), hit.getArticleNo()), hit);
        }
        List<Map<String, Object>> bound = new ArrayList<>();
        Set<String> used = new LinkedHashSet<>();
        if (block.getStatutes() != null) for (Map<String, Object> row : block.getStatutes()) {
            if (row == null) continue;
            DocumentPanelItem hit = byId.get(text(row.get("retrievalHitId")));
            if (hit == null) hit = byLawArticle.get(key(text(row.get("name")), text(row.get("articleNo"))));
            if (hit != null && used.add(hit.getRetrievalHitId())) bound.add(CitationResolutionService.overwriteStatuteFromHit(row, hit));
        }
        for (DocumentPanelItem hit : allowed) if (hit != null && StringUtils.hasText(hit.getRetrievalHitId()) && used.add(hit.getRetrievalHitId())) {
            bound.add(CitationResolutionService.overwriteStatuteFromHit(Map.of(), hit));
        }
        block.setStatutes(bound);
        block.setEmptyHint(null);
        List<String> sourceIds = new ArrayList<>(block.getSourceIds() == null ? List.of() : block.getSourceIds());
        for (DocumentPanelItem hit : allowed) if (hit != null && StringUtils.hasText(hit.getRetrievalHitId()) && !sourceIds.contains(hit.getRetrievalHitId())) sourceIds.add(hit.getRetrievalHitId());
        block.setSourceIds(sourceIds);
    }

    private static String key(String name, String article) { return text(name) + "|" + text(article); }
    private static String text(Object value) { return value == null ? "" : String.valueOf(value).trim(); }
}
