package com.moonligh.caseanalysis.material;

/** 下游只读页质量视图，仅暴露分析所需标量，不暴露 OCR 引擎类型。 */
public record MaterialPageQualityView(
        int pageNo,
        String status,
        String text,
        Double confidence,
        boolean tablePage) {

    public MaterialPageQualityView {
        status = status == null ? "UNKNOWN" : status;
        text = text == null ? "" : text;
    }
}
