package com.moonligh.caseanalysis.infra.docparse;

import lombok.Builder;
import lombok.Value;

@Value @Builder
public class OcrEvaluationMetrics {
    double characterErrorRate;
    double lineRecall;
    double amountAccuracy;
    double dateAccuracy;
    double caseNumberAccuracy;
    int groundTruthCharacters;
}
