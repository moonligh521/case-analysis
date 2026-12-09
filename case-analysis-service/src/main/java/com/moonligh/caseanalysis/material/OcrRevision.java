package com.moonligh.caseanalysis.material;

/** 一次 P01 OCR 工件版本。独立于 P02 总结 revision。 */
public record OcrRevision(
        String sessionId,
        String attachmentId,
        String revision,
        String parentRevision,
        String status,
        String contentRef,
        String sourceHash) {

    public static final String COMPLETED = "COMPLETED";
    public static final String FAILED = "FAILED";
}
