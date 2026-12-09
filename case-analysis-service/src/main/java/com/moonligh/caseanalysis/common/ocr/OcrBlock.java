package com.moonligh.caseanalysis.common.ocr;

/** 可审计的 OCR 文字块。不包含付款计划或法律意见字段。 */
public record OcrBlock(
        String blockId,
        int pageNo,
        String type,
        String text,
        OcrBox box,
        Double confidence,
        Integer readingOrder) {

    public OcrBlock {
        text = text == null ? "" : text;
        type = type == null ? "" : type;
    }

    public boolean tableLike() {
        String kind = type.toUpperCase();
        return kind.contains("TABLE") || "CELL".equals(kind);
    }
}
