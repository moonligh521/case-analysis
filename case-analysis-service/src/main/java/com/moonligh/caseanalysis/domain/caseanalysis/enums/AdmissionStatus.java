package com.moonligh.caseanalysis.domain.caseanalysis.enums;

/** P03 实体准入状态。 */
public enum AdmissionStatus {
    READY,
    /** 可继续全链路；待核/缺材只降置信度，不阻断。 */
    READY_WITH_RISK,
    /** 诊断可查看，但未达交付放行（与 BLOCKED_* 并存于会话展示）。 */
    DIAGNOSTIC_READY,
    BLOCKED_PARTY,
    BLOCKED_EVIDENCE,
    BLOCKED_QUALITY,
    DIAGNOSTIC_ONLY
}
