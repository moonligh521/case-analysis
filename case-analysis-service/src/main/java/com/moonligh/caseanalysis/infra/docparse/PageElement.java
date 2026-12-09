package com.moonligh.caseanalysis.infra.docparse;

import lombok.Builder;
import lombok.Value;

/**
 * 页/节内结构元素（E4）：表、图、印章等可溯源单元。
 */
@Value
@Builder(toBuilder = true)
public class PageElement {
    String elementId;
    int pageNo;
    PageLayoutKind kind;
    Double bboxX;
    Double bboxY;
    Double bboxW;
    Double bboxH;
    Double confidence;
    String text;
    /** TABLE 优先填 markdown 表 */
    String tableMarkdown;
    /** 图/印章预览（复用 page preview，本轮不新建上传） */
    String assetUrl;
    PageRecognizeStatus status;
}
