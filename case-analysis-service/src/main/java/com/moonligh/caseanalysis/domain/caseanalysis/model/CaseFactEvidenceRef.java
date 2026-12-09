package com.moonligh.caseanalysis.domain.caseanalysis.model;

import lombok.Data;

/**
 * 案件事实上的证据引用（与成果节点 {@link EvidenceRef} 分离，避免语义混用）。
 */
@Data
public class CaseFactEvidenceRef {
    private String evidenceId;
    private String attachmentId;
    private String materialFactId;
    private String fileName;
    private Integer pageNo;
    private String blockId;
    private String quote;
    /** DIRECT_PROOF | SUPPORT | CONTRADICT | CONTEXT_ONLY */
    private String relation;
    /** VERIFIED | PENDING_VERIFY | REJECTED | CANDIDATE */
    private String validationStatus;
    /** SYSTEM | LAWYER | USER */
    private String createdBy;
}
