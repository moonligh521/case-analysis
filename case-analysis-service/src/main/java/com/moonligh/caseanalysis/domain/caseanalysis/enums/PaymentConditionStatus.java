package com.moonligh.caseanalysis.domain.caseanalysis.enums;

/** 付款条件可证成状态（确定性门禁，禁止模型放宽）。 */
public enum PaymentConditionStatus {
    CLAUSE_CONFIRMED,
    CONDITION_PROVEN,
    UNPROVEN,
    CONFLICTED
}
