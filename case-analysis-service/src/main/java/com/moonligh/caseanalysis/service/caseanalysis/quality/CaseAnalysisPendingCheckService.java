package com.moonligh.caseanalysis.service.caseanalysis.quality;

import com.moonligh.caseanalysis.domain.caseanalysis.enterprise.CaseKnowledgeGraph;
import com.moonligh.caseanalysis.domain.caseanalysis.model.CaseOrganizeSnapshot;
import com.moonligh.caseanalysis.domain.caseanalysis.model.PendingCheck;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import org.springframework.stereotype.Component;

/** 统一案情梳理与知识图谱的待核项来源。 */
@Component
public class CaseAnalysisPendingCheckService {

    public void reconcile(CaseOrganizeSnapshot organize, CaseKnowledgeGraph graph) {
        if (organize == null) {
            return;
        }
        PendingCheckMerger.migrateLegacyIfNeeded(organize);
        List<PendingCheck> beforeOrganize = organize.getPendingCheckItems();
        List<PendingCheck> graphItems = graph == null ? List.of() : graph.getPendingCheckItems();
        List<PendingCheck> merged = PendingCheckMerger.merge(beforeOrganize, graphItems);
        organize.setPendingCheckItems(merged);
        PendingCheckLimiter.limitForDisplayAndDownstream(organize);
        PendingCheckMerger.normalizeSnapshot(organize);
        if (graph != null) {
            graph.setPendingCheckItems(new java.util.ArrayList<>(organize.getPendingCheckItems()));
            graph.setPendingChecks(organize.getPendingChecks());
            reportGraphMismatch(organize.getPendingCheckItems(), graphItems);
        }
    }

    private static void reportGraphMismatch(List<PendingCheck> authoritative, List<PendingCheck> graphOnly) {
        Set<String> authIds = new HashSet<>(PendingCheckMerger.checkIds(authoritative));
        int extra = 0;
        for (PendingCheck item : graphOnly) {
            if (item != null && item.getCheckId() != null && !authIds.contains(item.getCheckId())) {
                extra++;
            }
        }
        if (extra > 0) {
            PendingCheckMetrics.recordGraphMismatch(extra);
        }
    }
}
