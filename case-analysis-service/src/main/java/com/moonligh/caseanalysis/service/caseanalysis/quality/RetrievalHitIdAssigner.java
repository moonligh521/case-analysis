package com.moonligh.caseanalysis.service.caseanalysis.quality;

import com.moonligh.caseanalysis.domain.document.res.DocumentPanelItem;
import java.util.List;
import org.springframework.util.StringUtils;

/** 为检索命中分配 retrievalRunId 内稳定的 hit id。 */
public final class RetrievalHitIdAssigner {

    private RetrievalHitIdAssigner() {}

    public static void assignStatutes(List<DocumentPanelItem> hits, String retrievalRunId) {
        assign(hits, retrievalRunId, "law");
    }

    public static void assignCases(List<DocumentPanelItem> hits, String retrievalRunId) {
        assign(hits, retrievalRunId, "case");
    }

    private static void assign(List<DocumentPanelItem> hits, String retrievalRunId, String kind) {
        if (hits == null) {
            return;
        }
        String run = StringUtils.hasText(retrievalRunId) ? retrievalRunId : "run";
        for (int i = 0; i < hits.size(); i++) {
            DocumentPanelItem hit = hits.get(i);
            if (hit == null || StringUtils.hasText(hit.getRetrievalHitId())) {
                continue;
            }
            hit.setRetrievalHitId("hit-" + kind + "-" + run + "-" + i);
        }
    }
}
