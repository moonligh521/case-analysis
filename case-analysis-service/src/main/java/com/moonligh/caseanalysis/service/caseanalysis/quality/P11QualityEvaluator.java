package com.moonligh.caseanalysis.service.caseanalysis.quality;

import com.moonligh.caseanalysis.domain.caseanalysis.enums.CriticalDefectCode;
import com.moonligh.caseanalysis.domain.caseanalysis.enums.NodeQualityStatus;
import com.moonligh.caseanalysis.domain.caseanalysis.model.CriticalDefect;
import com.moonligh.caseanalysis.domain.caseanalysis.model.NodeQualityContext;
import com.moonligh.caseanalysis.domain.caseanalysis.model.NodeQualityReport;
import com.moonligh.caseanalysis.domain.caseanalysis.model.QualityDimensionScore;
import java.util.ArrayList;
import java.util.List;
import org.springframework.stereotype.Component;

/**
 * P11 聚合上游 {@link NodeQualityReport}：若存在报告且任一 FAILED，则本节点失败。
 */
@Component
public class P11QualityEvaluator implements NodeQualityEvaluator {

    @Override
    public String nodeCode() {
        return "P11";
    }

    @Override
    public NodeQualityReport evaluate(NodeQualityContext context) {
        NodeQualityContext ctx = context == null ? NodeQualityContext.builder().build() : context;
        List<NodeQualityReport> upstream =
                ctx.getUpstreamReports() == null ? List.of() : ctx.getUpstreamReports();
        List<CriticalDefect> defects = new ArrayList<>();
        int failedUpstream = 0;
        for (NodeQualityReport r : upstream) {
            if (r == null) {
                continue;
            }
            if (r.getStatus() == NodeQualityStatus.FAILED || !r.passed()) {
                failedUpstream++;
                defects.add(CriticalDefect.builder()
                        .code(mapUpstreamDefect(r))
                        .severity("CRITICAL")
                        .fieldPath(r.getNodeCode() == null ? "upstream" : r.getNodeCode())
                        .message("上游节点质量未通过: " + r.getNodeCode() + " score=" + r.getScore())
                        .sourceRefs(List.of())
                        .reRunHint("按 CriticalDefectCode 定向修复上游节点")
                        .build());
            }
        }

        int aggregate = upstream.isEmpty() ? 90 : Math.max(0, 100 - failedUpstream * 15);
        if (!defects.isEmpty()) {
            aggregate = Math.min(aggregate, 70);
        }
        List<QualityDimensionScore> dims = List.of(
                NodeQualityReports.dim("UPSTREAM_AGGREGATE", 70, Math.min(70, aggregate), "上游质量聚合"),
                NodeQualityReports.dim("PUBLISH_READINESS", 30, defects.isEmpty() ? 30 : 0, "发布就绪"));

        int score = Math.min(100, (Math.min(70, aggregate)) + (defects.isEmpty() ? 30 : 0));
        return NodeQualityReports.finalize(nodeCode(), score, dims, defects, ctx);
    }

    private static CriticalDefectCode mapUpstreamDefect(NodeQualityReport r) {
        if (r.getCriticalDefects() != null && !r.getCriticalDefects().isEmpty()) {
            CriticalDefect first = r.getCriticalDefects().get(0);
            if (first != null && first.getCode() != null) {
                return first.getCode();
            }
        }
        return CriticalDefectCode.RESULT_TAB_FAILED;
    }
}
