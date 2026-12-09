package com.moonligh.caseanalysis.infra.docparse;

import java.util.List;
import lombok.Builder;
import lombok.Value;
import lombok.extern.jackson.Jacksonized;

/** 页级可测质量信号；后续用于自适应预处理和置信度校准。 */
@Value
@Builder
@Jacksonized
public class PageQualityProfile {
    int pageNo;
    int width;
    int height;
    Double dpi;
    Integer orientation;
    Double blurScore;
    Double brightnessScore;
    Double contrastScore;
    Double shadowScore;
    Double skewAngle;
    Double perspectiveScore;
    Double textLayerTrustScore;
    boolean likelyBlank;
    boolean likelyPhoto;
    List<String> qualityFlags;
}
