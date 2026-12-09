package com.moonligh.caseanalysis.infra.docparse;

import lombok.Builder;
import lombok.Value;
import lombok.extern.jackson.Jacksonized;

/** 可审计的 OCR 文字块，是法律字段与原页之间的最小稳定桥梁。 */
@Value
@Builder
@Jacksonized
public class OcrTextBlock {
    String blockId;
    int pageNo;
    String type;
    String rawText;
    String normalizedText;
    BoundingBox bbox;
    Double detectionConfidence;
    Double recognitionConfidence;
    Integer readingOrder;
    String engine;
    String model;
    String textHash;
}
