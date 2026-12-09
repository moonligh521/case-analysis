package com.moonligh.caseanalysis.service.caseanalysis.retrieval;

import com.moonligh.caseanalysis.common.knowledge.court.CourtCatalog;
import com.moonligh.caseanalysis.domain.document.res.DocumentPanelItem;
import com.moonligh.caseanalysis.infra.caseanalysis.CaseAnalysisSessionDocument;
import com.moonligh.caseanalysis.infra.pkulaw.PkuLawCaseSearchService;
import com.moonligh.caseanalysis.infra.pkulaw.PkuLawProperties;
import java.util.ArrayList;
import java.util.List;
import lombok.RequiredArgsConstructor;
import lombok.extern.log4j.Log4j2;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

/**
 * 类案本院路：有承办法院时用 get_case_list(Court) 召回；失败返回空，由调用方保留全国路。
 */
@Log4j2
@Component
@RequiredArgsConstructor
public class SameCourtCaseRetrievalService {

    private final PkuLawProperties properties;
    private final PkuLawCaseSearchService caseSearchService;
    private final CaseQueryComposer queryComposer;
    private final ObjectProvider<CourtCatalog> courtCatalog;

    public List<DocumentPanelItem> retrieveForSimilarCases(CaseAnalysisSessionDocument doc) {
        if (!properties.isSameCourtCaseRetrievalEnabled() || doc == null || doc.getSync() == null
                || !StringUtils.hasText(doc.getSync().getCourt())) {
            return List.of();
        }
        String query = queryComposer.judgmentSampleQuery(doc);
        if (!StringUtils.hasText(query)) {
            return List.of();
        }
        String courtName = doc.getSync().getCourt();
        CourtCatalog catalog = courtCatalog.getIfAvailable();
        if (catalog != null) {
            courtName = catalog.resolveOfficialName(courtName);
        }
        try {
            return caseSearchService.searchByCourt(
                    query,
                    courtName,
                    Math.max(1, properties.getSameCourtCaseTopK()),
                    "类案本院路");
        } catch (Exception e) {
            log.warn("类案本院路失败，忽略并保留全国路: {}", e.getMessage());
            return List.of();
        }
    }

    /**
     * 同法官优先：达到 min 条则优先返回同法官（不足用同院补满到 topK）；否则返回原同院列表。
     */
    public static List<DocumentPanelItem> preferSameJudge(
            List<DocumentPanelItem> sameCourtHits, String judge, int minSameJudge, int topK) {
        if (sameCourtHits == null || sameCourtHits.isEmpty() || !StringUtils.hasText(judge)) {
            return sameCourtHits == null ? List.of() : new ArrayList<>(sameCourtHits);
        }
        List<DocumentPanelItem> sameJudge = new ArrayList<>();
        List<DocumentPanelItem> others = new ArrayList<>();
        for (DocumentPanelItem item : sameCourtHits) {
            if (CourtJudgeMatch.sameJudge(judge, item)) {
                sameJudge.add(item);
            } else {
                others.add(item);
            }
        }
        int min = Math.max(1, minSameJudge);
        if (sameJudge.size() < min) {
            log.info("同法官样本不足 sameJudge={} min={}，回退同院 size={}", sameJudge.size(), min, sameCourtHits.size());
            return new ArrayList<>(sameCourtHits);
        }
        List<DocumentPanelItem> out = new ArrayList<>(sameJudge);
        for (DocumentPanelItem o : others) {
            if (out.size() >= Math.max(1, topK)) {
                break;
            }
            out.add(o);
        }
        return out;
    }
}
