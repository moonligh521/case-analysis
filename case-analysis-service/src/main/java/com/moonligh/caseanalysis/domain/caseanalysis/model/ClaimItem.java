package com.moonligh.caseanalysis.domain.caseanalysis.model;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import lombok.Data;

/** 诉请与已证明事实分离，避免模型遗漏本金或把主张误升格为已证实。 */
@Data
public class ClaimItem {
    private String claimId;
    /** PRINCIPAL | INTEREST | LIQUIDATED_DAMAGES | COST */
    private String type;
    /** 兼容旧字段：等同 assertedAmount 的纯字符串展示。 */
    private String amount;
    /** 用户明确提出的金额（设计名 assertedAmount）。 */
    private BigDecimal assertedAmount;
    /** 兼容旧字段，与 assertedAmount 同步。 */
    private BigDecimal claimedAmount;
    /** 仅在有已核验材料支持时填写（设计名 provenDueAmount）。 */
    private BigDecimal provenDueAmount;
    /** 兼容旧字段，与 provenDueAmount 同步。 */
    private BigDecimal provenAmount;
    private String currency = "CNY";
    private String calculation;
    private String defendantPartyId;
    /** USER_ASSERTED | PARTIALLY_VERIFIED | VERIFIED | UNPROVEN | PENDING_VERIFY */
    private String status;
    private List<String> evidenceIds = new ArrayList<>();
    private List<String> missingEvidence = new ArrayList<>();

    public void syncAmountAliases() {
        if (assertedAmount == null && claimedAmount != null) assertedAmount = claimedAmount;
        if (claimedAmount == null && assertedAmount != null) claimedAmount = assertedAmount;
        if (provenDueAmount == null && provenAmount != null) provenDueAmount = provenAmount;
        if (provenAmount == null && provenDueAmount != null) provenAmount = provenDueAmount;
        BigDecimal display = assertedAmount != null ? assertedAmount : claimedAmount;
        if (display != null) amount = display.stripTrailingZeros().toPlainString();
    }
}
