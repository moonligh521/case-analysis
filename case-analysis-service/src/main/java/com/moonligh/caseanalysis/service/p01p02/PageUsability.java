package com.moonligh.caseanalysis.service.p01p02;

/** 单页是否可作为解析来源；不影响附件进入分析。 */
public enum PageUsability {
    READABLE,
    LOW_QUALITY,
    BLANK,
    DUPLICATE,
    UNREADABLE
}
