package com.moonligh.caseanalysis.service.caseanalysis.dispute.profile;

/** 单期付款条件画像。 */
public record PaymentConditionProfile(
        String phaseId,
        String amountOrRatio,
        String conditionText,
        EvidenceStatus conditionStatus,
        EvidenceStatus paidStatus) {}
