package com.moonligh.caseanalysis.material;

import java.util.List;

/** 下游只读页视图。不含 OCR 引擎、置信度或版面类型。 */
public record MaterialPageView(int pageNo, String text, List<MaterialBlockView> blocks) {

    public MaterialPageView {
        text = text == null ? "" : text;
        blocks = blocks == null ? List.of() : List.copyOf(blocks);
    }
}
