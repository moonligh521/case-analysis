package com.moonligh.caseanalysis.common.ocr;

/** 页级或文件级 OCR 状态。引擎不得据此推导案情结论。 */
public enum OcrStatus {
    SUCCEEDED,
    PARTIAL,
    FAILED,
    EMPTY
}
