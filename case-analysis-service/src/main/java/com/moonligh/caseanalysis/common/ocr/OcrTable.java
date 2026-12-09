package com.moonligh.caseanalysis.common.ocr;

/** 页内表格结构；markdown 保留引擎原文，不补全业务字段。 */
public record OcrTable(int pageNo, String markdown, Double confidence) {

    public OcrTable {
        markdown = markdown == null ? "" : markdown;
    }
}
