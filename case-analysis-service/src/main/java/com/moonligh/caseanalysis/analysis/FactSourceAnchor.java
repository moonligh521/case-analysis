package com.moonligh.caseanalysis.analysis;

/** 事实到来源区块的定位：附件、页码、OCR block。 */
public record FactSourceAnchor(
        String sourceId,
        String attachmentId,
        int pageNo,
        String blockId,
        String ocrRevision) {}
