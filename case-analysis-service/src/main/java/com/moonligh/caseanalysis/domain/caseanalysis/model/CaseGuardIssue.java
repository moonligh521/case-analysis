package com.moonligh.caseanalysis.domain.caseanalysis.model;

import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * 质检结构化问题（主链展示；旁路可引用 code）。
 */
@Data
@NoArgsConstructor
public class CaseGuardIssue {

    /** 问题码，如 EMPTY_PURIFY_REJECTED、AMOUNT_OVERLAP */
    private String code;

    /** BLOCK | PATCH | WARN */
    private String severity;

    /** 可选字段路径，如 opinion.sections */
    private String fieldPath;

    /** 人可读说明 */
    private String message;

    /** 失效模块：judgment / opinion / lawApply / evidence / extend / organize / dispute */
    private String module;

    /** 重跑建议，如「请重新生成裁判预测」 */
    private String reRunHint;

    /** 该问题关联的 canonical IDs。 */
    private java.util.List<String> relatedIds = new java.util.ArrayList<>();

    /** 最早可修复阶段，如 STEP2/P03。 */
    private String repairStep;

    /** MODEL | DETERMINISTIC | LEGACY_GATE。 */
    private String source;

    public CaseGuardIssue(
            String code,
            String severity,
            String fieldPath,
            String message,
            String module,
            String reRunHint) {
        this.code = code;
        this.severity = severity;
        this.fieldPath = fieldPath;
        this.message = message;
        this.module = module;
        this.reRunHint = reRunHint;
    }

    public CaseGuardIssue(String code, String severity, String fieldPath, String message) {
        this.code = code;
        this.severity = severity;
        this.fieldPath = fieldPath;
        this.message = message;
    }
}
