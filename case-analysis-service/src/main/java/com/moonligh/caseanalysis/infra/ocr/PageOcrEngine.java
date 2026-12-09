package com.moonligh.caseanalysis.infra.ocr;

/** 页级 OCR 引擎统一边界；执行器不再需要理解供应商协议。 */
public interface PageOcrEngine {

    String engineCode();

    boolean available();

    OcrEngineCapabilities capabilities();

    PageOcrResult recognize(OcrRequest request);
}
