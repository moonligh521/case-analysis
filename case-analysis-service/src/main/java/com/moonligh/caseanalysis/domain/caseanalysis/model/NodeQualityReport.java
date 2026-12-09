package com.moonligh.caseanalysis.domain.caseanalysis.model;

import com.moonligh.caseanalysis.domain.caseanalysis.enums.NodeQualityStatus;
import java.time.Instant;
import java.util.List;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

/** 节点质量报告：总分、维度分、关键缺陷与评估元数据。 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class NodeQualityReport {

    private String nodeCode;
    private int score;
    /** 封顶前原始维度合计；诊断分析用。 */
    private Integer rawScore;
    /** 红线封顶，如 84；无红线时为 null。 */
    private Integer scoreCap;
    /**
     * PASSED / FAILED_SCORE / FAILED_REDLINE / NOT_EVALUATED
     */
    private String qualityDisposition;
    /** DELIVERY / DIAGNOSTIC / NOT_EVALUATED / LEGACY */
    private String evaluationKind;
    private String notEvaluatedReason;
    /** SUCCEEDED / BLOCKED_UPSTREAM / NOT_RUN / FAILED_TECHNICAL */
    private String executionStatus;
    private NodeQualityStatus status;
    private List<QualityDimensionScore> dimensions;
    private List<CriticalDefect> criticalDefects;
    private String ruleVersion;
    private String evaluatorVersion;
    private String inputRevision;
    private String outputDigest;
    private Instant evaluatedAt;
    /** LOCAL=生成后局部评分；FINAL=P11 终检回写。 */
    private String phase;

    public boolean passed() {
        if ("NOT_EVALUATED".equalsIgnoreCase(qualityDisposition)
                || "NOT_EVALUATED".equalsIgnoreCase(evaluationKind)) {
            return false;
        }
        if (status == NodeQualityStatus.NOT_APPLICABLE) {
            return false;
        }
        return score >= 85
                && status == NodeQualityStatus.PASSED
                && (criticalDefects == null || criticalDefects.isEmpty());
    }
}
