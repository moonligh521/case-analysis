package com.moonligh.caseanalysis.domain.caseanalysis.model;

/** Canonical CaseFact semantic vocabulary used by producers and deterministic validators. */
public enum CaseFactSemanticType {
    CASE_FACT,
    OTHER,
    USER_ASSERTION,
    CONTRACT_RELATION,
    FORMATION,
    CONTRACT_FORMATION,
    VALIDITY,
    PRIMARY_OBLIGATION,
    PERFORMANCE,
    CONTRACT_PERFORMANCE,
    OBLIGATION_TRIGGER,
    PAYMENT_DUE,
    PAYMENT,
    BREACH,
    DEFENCE_EXEMPTION,
    LOSS,
    CONTRACT_DAMAGES,
    CONTRACT_CAUSATION,
    LIABILITY_SCOPE,
    LIMITATION_PROCEDURE,
    SALE_SUBJECT,
    SALE_QUANTITY_QUALITY,
    SALE_PRICE,
    AMOUNT,
    DELIVERY,
    ACCEPTANCE,
    RISK_TRANSFER,
    TITLE_TRANSFER,
    GOODS_QUALITY,
    SERVICE_SCOPE,
    SERVICE_STANDARD,
    SERVICE_PERFORMANCE,
    SERVICE_ACCEPTANCE,
    SERVICE_FEE_TRIGGER,
    COOPERATION_OBLIGATION,
    DATA_IP_CONFIDENTIALITY,
    PROTECTED_INTEREST,
    TORT_ACT,
    RESPONSIBLE_PARTY,
    ATTRIBUTION_BASIS,
    FAULT,
    DAMAGE,
    CAUSATION,
    JOINT_VICARIOUS_LIABILITY,
    MITIGATION_EXEMPTION,
    LOSS_ITEMS,
    COMPENSATION_SCOPE,
    TORT_LIMITATION,
    INJURY_FACT,
    DIAGNOSIS_TREATMENT,
    DISABILITY,
    MEDICAL_CAUSATION,
    MEDICAL_EXPENSE,
    LOST_INCOME,
    NURSING_NUTRITION,
    DEPENDENT_DEATH_EXPENSE,
    MANAGEMENT_DUTY,
    DANGEROUS_CONDITION,
    WARNING_PROTECTION,
    TEMPORAL_SEQUENCE,
    CAUSAL_MECHANISM;

    public String code() {
        return name();
    }

    public static CaseFactSemanticType from(String value) {
        if (value == null) return OTHER;
        try {
            return valueOf(value.trim().toUpperCase(java.util.Locale.ROOT));
        } catch (IllegalArgumentException ignored) {
            return OTHER;
        }
    }
}
