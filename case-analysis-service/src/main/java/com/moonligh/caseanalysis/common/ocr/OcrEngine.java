package com.moonligh.caseanalysis.common.ocr;

/** 页级 OCR 引擎 SPI。具体供应商适配器留在应用模块。 */
public interface OcrEngine {

    String engineCode();

    boolean available();

    OcrEngineResult recognize(OcrEngineRequest request);
}
