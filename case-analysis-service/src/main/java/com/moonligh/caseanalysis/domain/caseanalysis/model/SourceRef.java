package com.moonligh.caseanalysis.domain.caseanalysis.model;

/** P03 可使用的材料事实来源；只引用 Material SPI 标量。 */
public record SourceRef(
        String attachmentId,
        String fileName,
        Integer pageFrom,
        Integer pageTo,
        String factId,
        String quote,
        String confidence,
        SourceRefType type,
        String refId) {

    public SourceRef(
            String attachmentId,
            String fileName,
            Integer pageFrom,
            Integer pageTo,
            String factId,
            String quote,
            String confidence) {
        this(attachmentId, fileName, pageFrom, pageTo, factId, quote, confidence,
                SourceRefType.MATERIAL_SEGMENT, factId);
    }

    public SourceRef(
            String attachmentId, String fileName, Integer pageNo, String factId, String quote) {
        this(attachmentId, fileName, pageNo, pageNo, factId, quote, null,
                SourceRefType.MATERIAL_SEGMENT, factId);
    }

    /** 旧 JSON/UI 字段兼容。 */
    public Integer pageNo() {
        return pageFrom;
    }
}
