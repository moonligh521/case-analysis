package com.moonligh.caseanalysis.infra.ocr;

import lombok.Builder;
import lombok.Value;

@Value
@Builder
public class OcrEngineCapabilities {
    boolean coordinates;
    boolean tableStructure;
    boolean sealRecognition;
    boolean characterConfidence;
    boolean promptAware;
}
