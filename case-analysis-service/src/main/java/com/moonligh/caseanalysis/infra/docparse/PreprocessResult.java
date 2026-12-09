package com.moonligh.caseanalysis.infra.docparse;

import java.util.List;
import lombok.Builder;
import lombok.Value;

@Value
@Builder
public class PreprocessResult {
    byte[] originalPng;
    byte[] processedPng;
    List<AppliedTransform> transforms;
    PageQualityProfile before;
    PageQualityProfile after;
}
