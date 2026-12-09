package com.moonligh.caseanalysis.service.caseanalysis.quality;

import com.moonligh.caseanalysis.domain.caseanalysis.enums.CriticalDefectCode;
import com.moonligh.caseanalysis.domain.caseanalysis.model.CriticalDefect;
import com.moonligh.caseanalysis.domain.caseanalysis.model.NodeQualityContext;
import com.moonligh.caseanalysis.domain.caseanalysis.model.NodeQualityReport;
import com.moonligh.caseanalysis.domain.caseanalysis.model.QualityDimensionScore;
import java.util.ArrayList;
import java.util.List;

/** P04–P10 薄壳：结构完整性默认通过；降级路径（规则 fallback）封顶 84。 */
abstract class AbstractStructuralNodeQualityEvaluator implements NodeQualityEvaluator {

    @Override
    public final NodeQualityReport evaluate(NodeQualityContext context) {
        NodeQualityContext ctx = context == null ? NodeQualityContext.builder().build() : context;
        List<CriticalDefect> defects = new ArrayList<>();
        int structural = 70;
        int schema = 20;
        if (ctx.isStructuralIncomplete()) {
            structural = 20;
            defects.add(CriticalDefect.builder()
                    .code(CriticalDefectCode.RESULT_TAB_FAILED)
                    .severity("CRITICAL")
                    .fieldPath(nodeCode())
                    .message(nodeCode() + " 结构不完整")
                    .sourceRefs(List.of())
                    .reRunHint("补齐节点输出结构后重评")
                    .build());
        }
        int total = structural + schema + 10;
        if (ctx.isDegraded() && !ctx.isStructuralIncomplete()) {
            // 规则降级可交付补证草案，但不得打「完整延展/意见」满分
            total = Math.min(total, 84);
        }
        List<QualityDimensionScore> dims = List.of(
                NodeQualityReports.dim("STRUCTURAL_COMPLETENESS", 70, structural, "输出结构完整性"),
                NodeQualityReports.dim("SCHEMA_DEFAULT", 20, schema, "占位维度，后续任务充实"),
                NodeQualityReports.dim("BASELINE", 10, 10, "基线分"));
        return NodeQualityReports.finalize(nodeCode(), total, dims, defects, ctx);
    }
}
