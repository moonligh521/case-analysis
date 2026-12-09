package com.moonligh.caseanalysis.infra.docparse;

import lombok.Builder;
import lombok.Value;
import lombok.extern.jackson.Jacksonized;

/** 原生文本、主 OCR、兜底 OCR 或法律校验之间的可追溯冲突。 */
@Value
@Builder
@Jacksonized
public class OcrConflict {
    String conflictId;
    int pageNo;
    BoundingBox bbox;
    String conflictType;
    String nativeValue;
    String primaryValue;
    String secondaryValue;
    String selectedValue;
    String selectionReason;
    Double confidence;
    boolean requiresReview;
}
