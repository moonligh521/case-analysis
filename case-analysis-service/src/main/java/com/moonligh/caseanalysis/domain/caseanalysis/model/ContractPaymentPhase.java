package com.moonligh.caseanalysis.domain.caseanalysis.model;

import com.moonligh.caseanalysis.domain.caseanalysis.enums.PaymentConditionStatus;
import lombok.Data;
import java.util.ArrayList;
import java.util.List;
import org.springframework.util.StringUtils;

/** Contract payment milestone retained from P03 for all downstream contract analysis. */
@Data
public class ContractPaymentPhase {
    /** 条款/期次标识，如“3.1”或“第一期”；不能使用 Integer，否则会丢失合同条款编号。 */
    private String phase;
    private String ratio;
    private String amount;
    private String conditions;
    private String dueRule;
    private String source;
    /** CONFIRMED / TO_VERIFY / CLAIM. */
    private String status;
    /** 新页段事实链路的精确来源；同一比例不同期次不得据此合并。 */
    private List<String> evidenceFactIds = new ArrayList<>();
    private List<String> evidencePages = new ArrayList<>();
    /**
     * 付款条件状态字符串（与 {@link PaymentConditionStatus} 对齐）。
     * 仅允许 {@link com.moonligh.caseanalysis.service.caseanalysis.quality.PaymentConditionStateMachine} 写入
     * {@code CONDITION_PROVEN}。
     */
    private String conditionStatus;
    /** 条款来源事实 ID。 */
    private List<String> clauseSourceIds = new ArrayList<>();
    /** 条件成就证据来源 ID。 */
    private List<String> conditionEvidenceSourceIds = new ArrayList<>();
    /** 缺失的必要条件类型码。 */
    private List<String> missingEvidenceTypes = new ArrayList<>();
    /** NOT_CONFIRMED / CLAIMED / DUE；用户欠款主张不得把四期都写成已到期。 */
    private String claimStatus;
    /** 逐期争议或其核验状态；不得用全案笼统争点替代。 */
    private String dispute;
    /** Atomic prerequisite ledger; `conditions` stays for compatible display. */
    private List<PaymentConditionItem> conditionItems = new ArrayList<>();

    /** Typed view of {@link #conditionStatus}; null if blank or unknown. */
    public PaymentConditionStatus conditionStatusEnum() {
        if (!StringUtils.hasText(conditionStatus)) {
            return null;
        }
        try {
            return PaymentConditionStatus.valueOf(conditionStatus.trim());
        } catch (IllegalArgumentException ex) {
            // legacy PROVEN → CONDITION_PROVEN
            if ("PROVEN".equalsIgnoreCase(conditionStatus.trim())) {
                return PaymentConditionStatus.CONDITION_PROVEN;
            }
            return null;
        }
    }

    /** Preferred setter used by the state machine. */
    public void applyConditionStatus(PaymentConditionStatus status) {
        this.conditionStatus = status == null ? null : status.name();
    }
}
