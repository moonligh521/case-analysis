package com.moonligh.caseanalysis.domain.caseanalysis.enums;

public enum CaseAnalysisErrorCode {
    STEP_NOT_ALLOWED,
    REVISION_CONFLICT,
    IDEMPOTENCY_CONFLICT,
    OCR_NOT_CONFIRMED,
    P02_NOT_READY,
    P03_NOT_READY,
    P05_NOT_READY,
    MINIMUM_INPUT_MISSING,
    RUNNING,
    STALE_RESULT
}
