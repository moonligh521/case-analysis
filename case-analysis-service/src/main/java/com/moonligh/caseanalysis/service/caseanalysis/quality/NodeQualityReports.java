package com.moonligh.caseanalysis.service.caseanalysis.quality;

import com.moonligh.caseanalysis.domain.caseanalysis.enums.NodeQualityStatus;
import com.moonligh.caseanalysis.domain.caseanalysis.model.CriticalDefect;
import com.moonligh.caseanalysis.domain.caseanalysis.model.NodeQualityContext;
import com.moonligh.caseanalysis.domain.caseanalysis.model.NodeQualityReport;
import com.moonligh.caseanalysis.domain.caseanalysis.model.QualityDimensionScore;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;

/** 组装 {@link NodeQualityReport} 的公共逻辑。 */
public final class NodeQualityReports {

    public static final String RULE_VERSION = "2026.09.08";
    public static final String EVALUATOR_VERSION = "1.0.0";

    private NodeQualityReports() {}

    public static NodeQualityReport finalize(
            String nodeCode,
            int rawScore,
            List<QualityDimensionScore> dimensions,
            List<CriticalDefect> defects,
            NodeQualityContext ctx) {
        return finalize(nodeCode, rawScore, null, "DELIVERY", dimensions, defects, ctx);
    }

    public static NodeQualityReport finalize(
            String nodeCode,
            int rawScore,
            Integer scoreCap,
            String evaluationKind,
            List<QualityDimensionScore> dimensions,
            List<CriticalDefect> defects,
            NodeQualityContext ctx) {
        int raw = Math.max(0, Math.min(100, rawScore));
        Integer cap = scoreCap;
        int score = cap == null ? raw : Math.min(raw, Math.max(0, Math.min(100, cap)));
        List<CriticalDefect> critical = defects == null ? List.of() : List.copyOf(defects);
        String disposition;
        NodeQualityStatus status;
        if ("NOT_EVALUATED".equalsIgnoreCase(evaluationKind)) {
            disposition = "NOT_EVALUATED";
            status = NodeQualityStatus.NOT_APPLICABLE;
            score = 0;
        } else if (cap != null && raw > score) {
            disposition = "FAILED_REDLINE";
            status = NodeQualityStatus.FAILED;
        } else if (score >= 85 && critical.isEmpty()) {
            disposition = "PASSED";
            status = NodeQualityStatus.PASSED;
        } else {
            disposition = "FAILED_SCORE";
            status = NodeQualityStatus.FAILED;
        }
        return NodeQualityReport.builder()
                .nodeCode(nodeCode)
                .score(score)
                .rawScore(raw)
                .scoreCap(cap)
                .qualityDisposition(disposition)
                .evaluationKind(evaluationKind == null ? "DELIVERY" : evaluationKind)
                .executionStatus("NOT_EVALUATED".equalsIgnoreCase(evaluationKind) ? "BLOCKED_UPSTREAM" : "SUCCEEDED")
                .status(status)
                .phase("LOCAL")
                .dimensions(dimensions == null ? List.of() : List.copyOf(dimensions))
                .criticalDefects(critical)
                .ruleVersion(RULE_VERSION)
                .evaluatorVersion(EVALUATOR_VERSION)
                .inputRevision(ctx == null ? null : ctx.getInputRevision())
                .outputDigest(ctx == null ? null : ctx.getOutputDigest())
                .evaluatedAt(Instant.now())
                .build();
    }

    public static NodeQualityReport notEvaluated(String nodeCode, String reason) {
        return NodeQualityReport.builder()
                .nodeCode(nodeCode)
                .score(0)
                .rawScore(null)
                .scoreCap(null)
                .qualityDisposition("NOT_EVALUATED")
                .evaluationKind("NOT_EVALUATED")
                .notEvaluatedReason(reason)
                .executionStatus("BLOCKED_UPSTREAM")
                .status(NodeQualityStatus.NOT_APPLICABLE)
                .phase("FINAL")
                .dimensions(List.of())
                .criticalDefects(List.of())
                .ruleVersion(RULE_VERSION)
                .evaluatorVersion(EVALUATOR_VERSION)
                .evaluatedAt(Instant.now())
                .build();
    }

    static QualityDimensionScore dim(String code, int max, int actual, String reason) {
        return QualityDimensionScore.builder()
                .code(code)
                .maxScore(max)
                .actualScore(Math.max(0, Math.min(max, actual)))
                .reason(reason)
                .evidenceRefs(new ArrayList<>())
                .build();
    }
}
