package com.moonligh.caseanalysis.domain.caseanalysis.enums;

/** 节点质量门禁结果；SUCCEEDED ≠ QUALITY_PASSED。 */
public enum NodeQualityStatus {
    PENDING,
    PASSED,
    FAILED,
    NOT_APPLICABLE
}
