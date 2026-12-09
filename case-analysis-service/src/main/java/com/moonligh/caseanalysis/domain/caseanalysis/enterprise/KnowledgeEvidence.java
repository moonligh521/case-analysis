package com.moonligh.caseanalysis.domain.caseanalysis.enterprise;

import lombok.Data;

@Data
public class KnowledgeEvidence {
    private String id;
    private String attachmentId;
    private String fileName;
    private String locator;
    private String excerpt;
    private KnowledgeStatus status = KnowledgeStatus.CLAIMED;
}
