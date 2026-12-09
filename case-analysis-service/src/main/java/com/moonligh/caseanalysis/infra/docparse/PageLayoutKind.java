package com.moonligh.caseanalysis.infra.docparse;

/** 页版面成分（P1：整页打标，暂不切块）。 */
public enum PageLayoutKind {
    PLAIN_TEXT,
    TABLE,
    CHAT_SCREENSHOT,
    FORM_RECEIPT,
    PHOTO_STAMP,
    MIXED,
    UNKNOWN
}
