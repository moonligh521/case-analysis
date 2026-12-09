package com.moonligh.caseanalysis.common.knowledge;

/** 统一案例命中。sourceId 与检索 retrievalHitId 对齐。 */
public record CaseHit(
        String sourceId,
        String caseNo,
        String title,
        String court,
        String decisionDate,
        String issueDate) {

    public CaseHit {
        sourceId = sourceId == null ? "" : sourceId.trim();
        caseNo = caseNo == null ? "" : caseNo;
        title = title == null ? "" : title;
        court = court == null ? "" : court;
        decisionDate = decisionDate == null ? "" : decisionDate;
        issueDate = issueDate == null ? "" : issueDate;
    }
}
