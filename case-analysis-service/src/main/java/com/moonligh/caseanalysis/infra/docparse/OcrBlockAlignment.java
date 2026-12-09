package com.moonligh.caseanalysis.infra.docparse;

import lombok.Builder;
import lombok.Value;

@Value @Builder
public class OcrBlockAlignment {
    OcrTextBlock primary;
    OcrTextBlock secondary;
    double bboxIou;
    double textSimilarity;
}
