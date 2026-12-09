package com.moonligh.caseanalysis.service.caseanalysis.quality;

import com.moonligh.caseanalysis.domain.caseanalysis.enterprise.CaseKnowledgeGraph;
import com.moonligh.caseanalysis.domain.caseanalysis.model.PendingCheck;
import java.util.List;
import org.springframework.util.StringUtils;

/** 图谱待核项唯一写入入口：禁止直接向 pendingChecks 追加裸字符串。 */
public final class GraphPendingCheckSupport {

    private GraphPendingCheckSupport() {}

    public static void add(CaseKnowledgeGraph graph, PendingCheck item) {
        if (graph == null || item == null || !StringUtils.hasText(item.getCheckId())) {
            return;
        }
        if (hasCheckId(graph, item.getCheckId())) {
            return;
        }
        graph.setPendingCheckItems(PendingCheckMerger.merge(graph.getPendingCheckItems(), List.of(item)));
        graph.setPendingChecks(PendingCheckMerger.toLegacyDisplay(graph.getPendingCheckItems()));
        PendingCheckMetrics.recordProduced(item.getProducer(), item.getKind());
    }

    public static boolean hasCheckId(CaseKnowledgeGraph graph, String checkId) {
        if (graph == null || !StringUtils.hasText(checkId)) {
            return false;
        }
        return PendingCheckMerger.checkIds(graph.getPendingCheckItems()).contains(checkId);
    }
}
