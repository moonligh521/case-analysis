package com.moonligh.caseanalysis.common.knowledge;

/** 统一法规命中。sourceId 与检索 retrievalHitId 对齐。 */
public record StatuteHit(String sourceId, String lawName, String articleNo, String content) {

    public StatuteHit {
        sourceId = sourceId == null ? "" : sourceId.trim();
        lawName = lawName == null ? "" : lawName;
        articleNo = articleNo == null ? "" : articleNo;
        content = content == null ? "" : content;
    }
}
