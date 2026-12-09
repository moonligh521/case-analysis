package com.moonligh.caseanalysis.domain.caseanalysis.matter;

/** 材料页/段证据锚点。 */
public record EvidenceAnchor(
        String assetId,
        String assetVersion,
        String contentHash,
        Integer pageNo,
        String blockId,
        Integer charStart,
        Integer charEnd) {
    public EvidenceAnchor {
        if (assetId == null || assetId.isBlank()) {
            throw new IllegalArgumentException("assetId 不能为空");
        }
        if (contentHash == null || contentHash.isBlank()) {
            throw new IllegalArgumentException("contentHash 不能为空");
        }
    }
}
