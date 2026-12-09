package com.moonligh.caseanalysis.common.ocr;

/** 原始页面像素坐标；原点为左上角。引擎未提供坐标时各字段为 0。 */
public record OcrBox(double x, double y, double width, double height, int pageWidth, int pageHeight) {

    public static OcrBox empty() {
        return new OcrBox(0, 0, 0, 0, 0, 0);
    }
}
