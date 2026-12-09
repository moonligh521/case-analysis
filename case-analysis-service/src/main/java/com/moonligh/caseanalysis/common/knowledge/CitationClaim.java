package com.moonligh.caseanalysis.common.knowledge;

/** 成果引用主张。sourceId 优先取 retrievalHitId。 */
public record CitationClaim(
        String sourceId,
        String lawName,
        String articleNo,
        String caseNo,
        String title,
        String court,
        String date) {

    public CitationClaim {
        sourceId = sourceId == null ? "" : sourceId.trim();
        lawName = lawName == null ? "" : lawName;
        articleNo = articleNo == null ? "" : articleNo;
        caseNo = caseNo == null ? "" : caseNo;
        title = title == null ? "" : title;
        court = court == null ? "" : court;
        date = date == null ? "" : date;
    }

    public static CitationClaim statute(String sourceId, String lawName, String articleNo) {
        return new CitationClaim(sourceId, lawName, articleNo, "", "", "", "");
    }

    public static CitationClaim caseRef(
            String sourceId, String caseNo, String title, String court, String date) {
        return new CitationClaim(sourceId, "", "", caseNo, title, court, date);
    }
}
