package com.moonligh.caseanalysis.service.caseanalysis.quality;

import com.moonligh.caseanalysis.common.knowledge.CaseHit;
import com.moonligh.caseanalysis.common.knowledge.CitationClaim;
import com.moonligh.caseanalysis.common.knowledge.SourceIdExactMatcher;
import com.moonligh.caseanalysis.common.knowledge.StatuteHit;
import com.moonligh.caseanalysis.domain.caseanalysis.model.CaseAnalysisResults;
import com.moonligh.caseanalysis.domain.caseanalysis.model.CaseGuardResult;
import com.moonligh.caseanalysis.domain.document.res.DocumentPanelItem;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

/**
 * 成果列出的法规必须匹配本次检索 lawName+articleNo；案例必须匹配案号或标题+法院+日期。
 */
@Component
public class CitationExactHitGate {

    private final CitationResolutionService citationResolutionService;

    public CitationExactHitGate(CitationResolutionService citationResolutionService) {
        this.citationResolutionService = citationResolutionService;
    }

    public void enforce(
            CaseAnalysisResults results,
            List<DocumentPanelItem> statuteHits,
            List<DocumentPanelItem> caseHits,
            CaseGuardResult guard) {
        citationResolutionService.resolve(results, statuteHits, caseHits, guard);
    }

    public CitationResolutionService.Resolution trimToHits(
            CaseAnalysisResults results,
            List<DocumentPanelItem> statuteHits,
            List<DocumentPanelItem> caseHits) {
        return citationResolutionService.trimToHits(results, statuteHits, caseHits);
    }

    static boolean matchesStatute(Map<String, Object> row, List<DocumentPanelItem> hits) {
        if (row == null || hits == null) {
            return false;
        }
        List<StatuteHit> mapped = new ArrayList<>();
        for (DocumentPanelItem hit : hits) {
            if (hit == null) {
                continue;
            }
            mapped.add(new StatuteHit(hit.getRetrievalHitId(), hit.getName(), hit.getArticleNo(), hit.getContent()));
        }
        return SourceIdExactMatcher.matchesStatute(
                CitationClaim.statute(
                        str(first(row, "retrievalHitId", "sourceId")),
                        str(first(row, "name", "lawName", "title")),
                        str(first(row, "articleNo", "article", "tiao"))),
                mapped);
    }

    static boolean matchesCase(Map<String, Object> row, List<DocumentPanelItem> hits) {
        if (row == null || hits == null) {
            return false;
        }
        List<CaseHit> mapped = new ArrayList<>();
        for (DocumentPanelItem hit : hits) {
            if (hit == null) {
                continue;
            }
            mapped.add(new CaseHit(
                    hit.getRetrievalHitId(),
                    hit.getCaseNo(),
                    hit.getTitle(),
                    hit.getCourt(),
                    hit.getDecisionDate(),
                    hit.getIssueDate()));
        }
        return SourceIdExactMatcher.matchesCase(
                CitationClaim.caseRef(
                        str(first(row, "retrievalHitId", "sourceId")),
                        str(first(row, "caseNo", "caseNumber")),
                        str(first(row, "title", "name")),
                        str(first(row, "court")),
                        str(first(row, "decisionDate", "date", "issueDate"))),
                mapped);
    }

    private static Object first(Map<String, Object> row, String... keys) {
        for (String k : keys) {
            Object v = row.get(k);
            if (v != null && StringUtils.hasText(String.valueOf(v))) {
                return v;
            }
        }
        return null;
    }

    private static String str(Object o) {
        return o == null ? "" : String.valueOf(o).trim();
    }
}
