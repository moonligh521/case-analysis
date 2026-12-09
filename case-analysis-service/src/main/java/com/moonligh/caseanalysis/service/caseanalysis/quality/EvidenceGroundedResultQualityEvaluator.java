package com.moonligh.caseanalysis.service.caseanalysis.quality;

import com.moonligh.caseanalysis.domain.caseanalysis.enums.CriticalDefectCode;
import com.moonligh.caseanalysis.domain.caseanalysis.model.CriticalDefect;
import com.moonligh.caseanalysis.domain.caseanalysis.model.NodeQualityContext;
import com.moonligh.caseanalysis.domain.caseanalysis.model.NodeQualityReport;
import com.moonligh.caseanalysis.domain.caseanalysis.model.QualityDimensionScore;
import java.util.ArrayList;
import java.util.List;

/** P06–P10 生产评分基类：内容、来源、争点覆盖、风险边界均为实质门槛。 */
abstract class EvidenceGroundedResultQualityEvaluator implements NodeQualityEvaluator {

    @Override
    public final NodeQualityReport evaluate(NodeQualityContext context) {
        NodeQualityContext ctx = context == null ? NodeQualityContext.builder().build() : context;
        List<CriticalDefect> defects = new ArrayList<>();
        int content = ctx.getResultContentItems() > 0 || ctx.isResultLegitimateEmpty() ? 35 : 0;
        int source = ctx.getResultSourceIds() > 0 || ctx.isResultLegitimateEmpty() ? 25 : 0;
        int coverage = ctx.getResultIssueCoverage() > 0 || ctx.isResultLegitimateEmpty() ? 20 : 0;
        int boundary = ctx.isResultBoundaryPresent() || ctx.isResultLegitimateEmpty() ? 10 : 0;
        int action = ctx.isResultLegitimateEmpty() ? 10 : actionScore(ctx);
        if (content == 0) add(defects, "输出为空或仅有壳结构", "补齐可审计的实体内容");
        if (source == 0) add(defects, "关键结论没有当前快照 sourceId", "补齐事实/法规/类案来源");
        if (coverage == 0) add(defects, "未覆盖任何当前争议焦点", "按争点生成对应内容");
        if (boundary == 0) add(defects, "未表达待核事实或风险边界", "补充风险、待核与相反结论");
        if (ctx.isStructuralIncomplete()) add(defects, "输出结构不完整", "仅重跑当前成果 Tab");
        int total = content + source + coverage + boundary + action;
        if (ctx.isDegraded()) total = Math.min(total, 84);
        List<QualityDimensionScore> dims = List.of(
                NodeQualityReports.dim("SUBSTANTIVE_CONTENT", 35, content, "实体内容完整性"),
                NodeQualityReports.dim("SOURCE_GROUNDING", 25, source, "事实/检索来源可追溯"),
                NodeQualityReports.dim("ISSUE_COVERAGE", 20, coverage, "争点覆盖"),
                NodeQualityReports.dim("RISK_BOUNDARY", 10, boundary, "风险与待核边界"),
                NodeQualityReports.dim("ACTIONABLE_STRUCTURE", 10, action, "可执行结构"));
        return NodeQualityReports.finalize(nodeCode(), total, dims, defects, ctx);
    }

    protected int actionScore(NodeQualityContext ctx) {
        return ctx.getResultActionItems() > 0 ? 10 : 5;
    }

    private void add(List<CriticalDefect> defects, String message, String hint) {
        defects.add(CriticalDefect.builder().code(CriticalDefectCode.RESULT_TAB_FAILED)
                .severity("CRITICAL").fieldPath(nodeCode()).message(nodeCode() + " " + message)
                .sourceRefs(List.of()).reRunHint(hint).build());
    }
}
