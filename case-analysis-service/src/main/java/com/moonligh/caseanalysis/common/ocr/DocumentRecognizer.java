package com.moonligh.caseanalysis.common.ocr;

/** 文件级识别入口：只产出 {@link OcrArtifact}，不做材料总结。 */
public interface DocumentRecognizer {

    OcrArtifact recognize(DocumentRecognizeCommand command);
}
