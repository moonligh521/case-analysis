package com.moonligh.caseanalysis.domain.caseanalysis.enums;

/** 主体同一性人工核验结论。 */
public enum PartyVerificationStatus {
    VERIFIED_SAME,
    VERIFIED_DIFFERENT,
    PENDING_MANUAL,
    NOT_REQUIRED,
    /** 被新 factRevision 替代，不再阻断下游。 */
    SUPERSEDED
}
