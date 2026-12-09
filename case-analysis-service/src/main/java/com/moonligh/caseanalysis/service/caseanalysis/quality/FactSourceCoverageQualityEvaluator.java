package com.moonligh.caseanalysis.service.caseanalysis.quality;

import com.moonligh.caseanalysis.analysis.DefaultFactSourceCoverageGate;
import com.moonligh.caseanalysis.analysis.FactSourceCoverageGate;
import com.moonligh.caseanalysis.domain.caseanalysis.enums.CriticalDefectCode;
import com.moonligh.caseanalysis.domain.caseanalysis.model.CriticalDefect;
import com.moonligh.caseanalysis.domain.caseanalysis.model.NodeQualityContext;
import com.moonligh.caseanalysis.domain.caseanalysis.model.NodeQualityReport;
import com.moonligh.caseanalysis.domain.caseanalysis.model.QualityDimensionScore;
import java.util.ArrayList;
import java.util.List;
import org.springframework.stereotype.Component;

/**
 * P02 事实来源覆盖与附件消费完整性。优先使用上下文中的 gate 结果；否则回落到
 * {@link DefaultFactSourceCoverageGate}。
 */
@Component
public class FactSourceCoverageQualityEvaluator implements NodeQualityEvaluator {

    private final FactSourceCoverageGate factSourceCoverageGate;

    public FactSourceCoverageQualityEvaluator() {
        this(new DefaultFactSourceCoverageGate());
    }

    public FactSourceCoverageQualityEvaluator(FactSourceCoverageGate factSourceCoverageGate) {
        this.factSourceCoverageGate =
                factSourceCoverageGate == null ? new DefaultFactSourceCoverageGate() : factSourceCoverageGate;
    }

    @Override
    public String nodeCode() {
        return "P02";
    }

    @Override
    public NodeQualityReport evaluate(NodeQualityContext context) {
        NodeQualityContext ctx = context == null ? NodeQualityContext.builder().build() : context;
        List<CriticalDefect> defects = new ArrayList<>();

        FactSourceCoverageGate.GateResult gate = ctx.getFactSourceGateResult();
        if (gate == null && ctx.getFactSummary() != null) {
            gate = factSourceCoverageGate.validate(ctx.getFactSummary(), ctx.getOcrRevisions());
        }

        int sourceScore = 50;
        int attachmentScore = 50;
        if (gate != null) {
            if (gate.passed()) {
                sourceScore = 50;
            } else {
                sourceScore = 0;
                defects.add(CriticalDefect.builder()
                        .code(CriticalDefectCode.FACT_SOURCE_MISSING)
                        .severity("CRITICAL")
                        .fieldPath("facts.sources")
                        .message(gate.message() == null ? "事实来源覆盖不足" : gate.message())
                        .sourceRefs(List.of())
                        .reRunHint("补齐 CONFIRMED 事实的附件/页码来源后重跑 P02")
                        .build());
            }
        } else if (ctx.getFactSummary() == null && ctx.getAttachmentCoverageComplete() == null) {
            // 未接线：默认结构通过分
            sourceScore = 45;
            attachmentScore = 45;
        }

        if (Boolean.FALSE.equals(ctx.getAttachmentCoverageComplete())) {
            attachmentScore = 0;
            defects.add(CriticalDefect.builder()
                    .code(CriticalDefectCode.ATTACHMENT_COVERAGE_MISSING)
                    .severity("CRITICAL")
                    .fieldPath("attachments.consumption")
                    .message("附件消费台账不完整")
                    .sourceRefs(List.of())
                    .reRunHint("确保每附件有最终消费状态后再进入 P03")
                    .build());
        } else if (Boolean.TRUE.equals(ctx.getAttachmentCoverageComplete())) {
            attachmentScore = 50;
        }

        List<QualityDimensionScore> dims = List.of(
                NodeQualityReports.dim("FACT_SOURCE_COVERAGE", 50, sourceScore, "CONFIRMED 事实可回溯 OCR"),
                NodeQualityReports.dim("ATTACHMENT_CONSUMPTION", 50, attachmentScore, "附件台账最终状态"));

        return NodeQualityReports.finalize(nodeCode(), sourceScore + attachmentScore, dims, defects, ctx);
    }
}
