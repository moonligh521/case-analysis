package com.moonligh.caseanalysis.infra.dashscope;

/**
 * OCR 所用多模态模型名。实现可在 analysis 模型中台。
 */
public interface OcrModelLookup {

    String ocrModelName();
}
