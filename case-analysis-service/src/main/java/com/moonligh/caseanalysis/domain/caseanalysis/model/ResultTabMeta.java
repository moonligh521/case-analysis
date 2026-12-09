package com.moonligh.caseanalysis.domain.caseanalysis.model;

import lombok.Data;

/**
 * 单个成果 Tab 的生成元数据（judgment / lawApply / opinion / evidence / extend）。
 */
@Data
public class ResultTabMeta {

    /** GENERATING | COMPLETED | BLOCKED | FAILED_TECHNICAL | NO_DATA | FAILED | SUPERSEDED */
    private String status;

    /**
     * 业务态：NORMAL | NO_DATA | DEGRADED | BLOCKED_EVIDENCE_GAP。
     * 与 {@link #status}（技术终态）分离：规则兜底可 COMPLETED+DEGRADED。
     */
    private String businessStatus;

    /** SUCCEEDED | BLOCKED | FAILED_TECHNICAL | SUPERSEDED | DEGRADED | RULE_BASED_OK（revision 投影） */
    private String outcome;

    private String revisionId;

    private String validateStatus;

    private String errorMessage;

    private String noDataReason;

    private String generatedAt;
}
