package com.moonligh.caseanalysis.common.ocr;

/** 页级 OCR 引擎入参。不含案情 Prompt 或付款计划字段。 */
public record OcrEngineRequest(
        String attachmentId,
        int pageNo,
        byte[] image,
        String mimeType,
        boolean needCoordinates,
        boolean needTableStructure) {

    public OcrEngineRequest {
        mimeType = mimeType == null || mimeType.isBlank() ? "image/png" : mimeType;
        image = image == null ? new byte[0] : image;
    }
}
