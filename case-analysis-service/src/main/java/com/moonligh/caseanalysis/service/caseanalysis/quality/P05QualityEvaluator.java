package com.moonligh.caseanalysis.service.caseanalysis.quality;

import com.moonligh.caseanalysis.domain.caseanalysis.enums.CriticalDefectCode;
import com.moonligh.caseanalysis.domain.caseanalysis.model.CriticalDefect;
import com.moonligh.caseanalysis.domain.caseanalysis.model.NodeQualityContext;
import com.moonligh.caseanalysis.domain.caseanalysis.model.NodeQualityReport;
import com.moonligh.caseanalysis.domain.caseanalysis.model.QualityDimensionScore;
import com.moonligh.caseanalysis.service.caseanalysis.retrieval.RetrievalClosureStatus;
import java.util.ArrayList;
import java.util.List;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

/**
 * P05 检索闭环质量：CLOSED 可引用；NO_* 合法空结果可通过；FAILED 阻断。
 */
@Component
public class P05QualityEvaluator implements NodeQualityEvaluator {

    @Override
    public String nodeCode() {
        return "P05";
    }

    @Override
    public NodeQualityReport evaluate(NodeQualityContext context) {
        NodeQualityContext ctx = context == null ? NodeQualityContext.builder().build() : context;
        List<CriticalDefect> defects = new ArrayList<>();

        int closure = scoreClosure(ctx, defects);
        int citeGate = scoreCiteGate(ctx, defects);
        int structure = ctx.isStructuralIncomplete() ? 10 : 20;

        if (ctx.isStructuralIncomplete()) {
            defects.add(CriticalDefect.builder()
                    .code(CriticalDefectCode.RESULT_TAB_FAILED)
                    .severity("CRITICAL")
                    .fieldPath("P05")
                    .message("P05 输出结构不完整")
                    .sourceRefs(List.of())
                    .reRunHint("补齐阐述与检索闭环后再评")
                    .build());
        }

        List<QualityDimensionScore> dims = List.of(
                NodeQualityReports.dim("RETRIEVAL_CLOSURE", 50, closure, "检索闭环状态"),
                NodeQualityReports.dim("CITATION_GATE", 30, citeGate, "未验证引用门禁"),
                NodeQualityReports.dim("STRUCTURE", 20, structure, "输出结构"));

        return NodeQualityReports.finalize(nodeCode(), closure + citeGate + structure, dims, defects, ctx);
    }

    private static int scoreClosure(NodeQualityContext ctx, List<CriticalDefect> defects) {
        List<String> statuses =
                ctx.getRetrievalClosureStatuses() == null ? List.of() : ctx.getRetrievalClosureStatuses();
        if (statuses.isEmpty()) {
            return 35;
        }
        int ok = 0;
        for (String raw : statuses) {
            if (!StringUtils.hasText(raw)) {
                continue;
            }
            RetrievalClosureStatus status;
            try {
                status = RetrievalClosureStatus.valueOf(raw.trim());
            } catch (IllegalArgumentException ex) {
                continue;
            }
            if (status == RetrievalClosureStatus.FAILED) {
                defects.add(CriticalDefect.builder()
                        .code(CriticalDefectCode.CITATION_UNRESOLVED)
                        .severity("CRITICAL")
                        .fieldPath("retrievalClosures")
                        .message("检索基础设施失败")
                        .sourceRefs(List.of())
                        .reRunHint("修复检索通道后重跑 P05")
                        .build());
                return 0;
            }
            if (status == RetrievalClosureStatus.CLOSED || status.isLegitimateEmpty()) {
                ok++;
            }
        }
        return statuses.isEmpty() ? 35 : (int) Math.round(50.0 * ok / statuses.size());
    }

    private static int scoreCiteGate(NodeQualityContext ctx, List<CriticalDefect> defects) {
        if (ctx.isHasUnverifiedCitation()) {
            defects.add(CriticalDefect.builder()
                    .code(CriticalDefectCode.CITATION_UNRESOLVED)
                    .severity("CRITICAL")
                    .fieldPath("citations")
                    .message("存在未通过精确命中校验的引用")
                    .sourceRefs(List.of())
                    .reRunHint("CitationExactMatchGate 删除未命中引用")
                    .build());
            return 0;
        }
        return 30;
    }
}
