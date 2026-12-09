package com.moonligh.caseanalysis.domain.caseanalysis.model;

import lombok.Data;

/** 单一可引用证据身份；成果只保存 evidenceId，不再混用附件、事实与检索 ID。 */
@Data
public class EvidenceRef {
    private String evidenceId;
    /** ATTACHMENT | FACT | STATUTE | CASE | USER_ASSERTION */
    private String type;
    /** upload | OCR | P03 | MCP | manual */
    private String origin;
    private String locator;
    private String displayName;
    /** VERIFIED | CANDIDATE | PENDING_VERIFY | REJECTED */
    private String status;
    /** P06 | P07 | P08 | P09 | P10；空值表示仅可用于审计，不能由成果节点消费。 */
    private java.util.List<String> usableFor = new java.util.ArrayList<>();
    /** 例如 P07；用于把操作指引、候选条文明确排除出法律适用。 */
    private java.util.List<String> prohibitedFor = new java.util.ArrayList<>();
    /** 法条闭环状态：CONTENT_RESOLVED → AUTHORITY_VALIDATED → ISSUE_RELEVANCE_VALIDATED → CITABLE_FOR_P07。 */
    private String resolutionState;
    private String authorityLevel;
    private String issueId;
    private String sourceVersion;
    private String attachmentId;
    private String factId;
    private String retrievalHitId;
}
