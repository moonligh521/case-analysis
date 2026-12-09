package com.moonligh.caseanalysis.service.caseanalysis.quality;

/**
 * P03 证据账本中的确定性事实条目。
 * type: CONTRACT / PAYMENT / ACCEPTANCE / WARRANTY / PERFORMANCE
 * status: CONFIRMED / TO_VERIFY / RISK
 */
public record EvidenceFact(
        String type,
        String text,
        String materialName,
        String sourceFactId,
        Integer pageNo,
        String status) {

    public static final int MAX_TEXT_CHARS = 500;

    public EvidenceFact truncated() {
        if (text == null || text.length() <= MAX_TEXT_CHARS) {
            return this;
        }
        String head = text.substring(0, 240).trim();
        String tail = text.substring(text.length() - 240).trim();
        return new EvidenceFact(type, head + " … " + tail, materialName, sourceFactId, pageNo, status);
    }

    public String sortKey() {
        return (materialName == null ? "" : materialName) + "|"
                + (pageNo == null ? 0 : pageNo) + "|"
                + (sourceFactId == null ? "" : sourceFactId);
    }
}
