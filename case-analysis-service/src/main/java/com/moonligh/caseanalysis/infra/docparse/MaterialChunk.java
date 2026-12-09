package com.moonligh.caseanalysis.infra.docparse;

import lombok.Builder;
import lombok.Value;

/**
 * 材料分块（E3 + P2 结构语义字段）：供检索，默认不整包进 Agent。
 */
@Value
@Builder(toBuilder = true)
public class MaterialChunk {
    String chunkId;
    int pageFrom;
    int pageTo;
    int charStart;
    int charEnd;
    String text;
    /** 检索打分（仅 retrieve 结果有意义） */
    Double score;

    /** P2：节/页短标题（可选） */
    String section;
    /** P2：关联元素类型 TABLE/FORM/PLAIN/… */
    String elementType;
    /** P2：命中的 PageElement.elementId */
    String elementId;
    /**
     * P2 窄语义类型：TABLE_BLOCK | FORM_BLOCK | PLAIN | UNKNOWN
     * （非案由全集，不做向量）
     */
    String semanticType;
}
