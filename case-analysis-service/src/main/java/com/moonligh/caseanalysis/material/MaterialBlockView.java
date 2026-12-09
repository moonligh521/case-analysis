package com.moonligh.caseanalysis.material;

/** 下游只读块视图。 */
public record MaterialBlockView(String blockId, String text) {

    public MaterialBlockView {
        blockId = blockId == null ? "" : blockId;
        text = text == null ? "" : text;
    }
}
