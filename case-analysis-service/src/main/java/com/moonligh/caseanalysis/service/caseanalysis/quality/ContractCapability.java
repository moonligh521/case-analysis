package com.moonligh.caseanalysis.service.caseanalysis.quality;

/** 合同场景能力标签；一案可同时命中多个。 */
public enum ContractCapability {
    PAYMENT_SCHEDULE,
    DELIVERY_OR_ACCEPTANCE,
    WARRANTY_OR_RETENTION,
    SETTLEMENT_OR_RECONCILIATION,
    INVOICE_OR_TAX,
    CHANGE_OR_SUPPLEMENT,
    TERMINATION_OR_RESCISSION,
    LOAN_REPAYMENT,
    LEASE_RENT,
    GENERIC_CONTRACT
}
