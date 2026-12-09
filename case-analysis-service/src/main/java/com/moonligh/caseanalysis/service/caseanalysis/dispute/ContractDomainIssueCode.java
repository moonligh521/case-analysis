package com.moonligh.caseanalysis.service.caseanalysis.dispute;

/**
 * 通用合同争点领域码（非案件特例）。
 * 与画像侧 {@code ContractIssueType} 可映射，本枚举服务于 P04 IssueCandidate 契约。
 */
public enum ContractDomainIssueCode {
    CONTRACT_PARTY,
    PAYMENT_DUE,
    DELIVERY_ACCEPTANCE,
    QUALITY_OBJECTION,
    INVOICE_DELIVERY,
    DEFAULT_DAMAGE,
    LIMITATION;

    public static boolean isKnown(String raw) {
        if (raw == null || raw.isBlank()) {
            return false;
        }
        try {
            valueOf(raw.trim());
            return true;
        } catch (IllegalArgumentException ex) {
            return false;
        }
    }
}
