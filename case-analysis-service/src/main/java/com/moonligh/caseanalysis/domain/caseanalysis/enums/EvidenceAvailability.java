package com.moonligh.caseanalysis.domain.caseanalysis.enums;

/** 材料可得性诊断。 */
public enum EvidenceAvailability {
    PRESENT_AND_EXTRACTED,
    PRESENT_BUT_NOT_EXTRACTED,
    OCR_UNREADABLE,
    MATERIAL_NOT_PROVIDED,
    CONFLICTING,
    MANUAL_CONFIRM_REQUIRED
}
