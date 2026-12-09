package com.moonligh.caseanalysis.infra.docparse;

import lombok.Builder;
import lombok.Value;
import lombok.extern.jackson.Jacksonized;

/** 原始页面像素坐标；原点固定为左上角。 */
@Value
@Builder
@Jacksonized
public class BoundingBox {
    double x;
    double y;
    double width;
    double height;
    int pageWidth;
    int pageHeight;
}
