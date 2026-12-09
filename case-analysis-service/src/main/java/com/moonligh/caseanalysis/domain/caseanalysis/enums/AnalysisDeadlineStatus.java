package com.moonligh.caseanalysis.domain.caseanalysis.enums;

/** P02–P11 全局 300s 预算阶梯状态。 */
public enum AnalysisDeadlineStatus {
    NORMAL,
    WARNING_240S,
    NO_NEW_LONG_TASK_260S,
    FINALIZE_ONLY_280S,
    TIMEOUT_300S
}
