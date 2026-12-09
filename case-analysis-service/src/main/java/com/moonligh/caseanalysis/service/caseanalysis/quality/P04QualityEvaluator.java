package com.moonligh.caseanalysis.service.caseanalysis.quality;

import com.moonligh.caseanalysis.domain.caseanalysis.enums.CriticalDefectCode;
import com.moonligh.caseanalysis.domain.caseanalysis.model.CriticalDefect;
import com.moonligh.caseanalysis.domain.caseanalysis.model.NodeQualityContext;
import com.moonligh.caseanalysis.domain.caseanalysis.model.NodeQualityReport;
import com.moonligh.caseanalysis.domain.caseanalysis.model.QualityDimensionScore;
import java.util.ArrayList;
import java.util.List;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

/**
 * P04 争点映射质量：相关性 25 / 事实映射 25 / 优先级 25 / 边界 25。
 */
@Component
public class P04QualityEvaluator implements NodeQualityEvaluator {

    @Override
    public String nodeCode() {
        return "P04";
    }

    @Override
    public NodeQualityReport evaluate(NodeQualityContext context) {
        NodeQualityContext ctx = context == null ? NodeQualityContext.builder().build() : context;
        List<CriticalDefect> defects = new ArrayList<>();

        int relevance = scoreRelevance(ctx);
        int factMap = scoreFactMap(ctx, defects);
        int priority = scorePriority(ctx);
        int boundary = scoreBoundary(ctx, defects);

        List<QualityDimensionScore> dims = List.of(
                NodeQualityReports.dim("RELEVANCE", 25, relevance, "争点与案情相关性"),
                NodeQualityReports.dim("FACT_MAP", 25, factMap, "factIds 映射完整性"),
                NodeQualityReports.dim("PRIORITY", 25, priority, "优先级覆盖"),
                NodeQualityReports.dim("BOUNDARY", 25, boundary, "边界/无发明事实"));

        return NodeQualityReports.finalize(nodeCode(), relevance + factMap + priority + boundary, dims, defects, ctx);
    }

    private static int scoreRelevance(NodeQualityContext ctx) {
        List<NodeQualityContext.IssueCandidateHook> issues =
                ctx.getIssueCandidates() == null ? List.of() : ctx.getIssueCandidates();
        if (issues.isEmpty()) {
            return ctx.isStructuralIncomplete() ? 8 : 18;
        }
        return 25;
    }

    private static int scoreFactMap(NodeQualityContext ctx, List<CriticalDefect> defects) {
        List<NodeQualityContext.IssueCandidateHook> issues =
                ctx.getIssueCandidates() == null ? List.of() : ctx.getIssueCandidates();
        if (issues.isEmpty()) {
            return 16;
        }
        int withFacts = 0;
        for (NodeQualityContext.IssueCandidateHook issue : issues) {
            if (issue != null && issue.getFactIds() != null && !issue.getFactIds().isEmpty()) {
                withFacts++;
            }
        }
        if (withFacts < issues.size() || ctx.isHasUnmappedIssueFact()) {
            defects.add(CriticalDefect.builder()
                    .code(CriticalDefectCode.FACT_SOURCE_MISSING)
                    .severity("CRITICAL")
                    .fieldPath("disputes.factIds")
                    .message("争点缺少已存在 factIds 映射")
                    .sourceRefs(List.of())
                    .reRunHint("由 ContractIssueCandidateFactory 回填 factIds，禁止模型发明")
                    .build());
            return (int) Math.round(25.0 * withFacts / Math.max(1, issues.size()));
        }
        return 25;
    }

    private static int scorePriority(NodeQualityContext ctx) {
        List<NodeQualityContext.IssueCandidateHook> issues =
                ctx.getIssueCandidates() == null ? List.of() : ctx.getIssueCandidates();
        if (issues.isEmpty()) {
            return 16;
        }
        boolean anyPriority = issues.stream().anyMatch(i -> i != null && i.getPriority() != null);
        return anyPriority ? 25 : 18;
    }

    private static int scoreBoundary(NodeQualityContext ctx, List<CriticalDefect> defects) {
        if (ctx.isStructuralIncomplete()) {
            defects.add(CriticalDefect.builder()
                    .code(CriticalDefectCode.RESULT_TAB_FAILED)
                    .severity("CRITICAL")
                    .fieldPath("P04")
                    .message("P04 争点结构不完整或越界")
                    .sourceRefs(List.of())
                    .reRunHint("工厂优先产出候选后再做措辞合并")
                    .build());
            return 8;
        }
        List<NodeQualityContext.IssueCandidateHook> issues =
                ctx.getIssueCandidates() == null ? List.of() : ctx.getIssueCandidates();
        for (NodeQualityContext.IssueCandidateHook issue : issues) {
            if (issue == null || !StringUtils.hasText(issue.getIssueCode())) {
                return 16;
            }
        }
        return 25;
    }
}
