package com.moonligh.caseanalysis.domain.caseanalysis.model;

import lombok.Data;
import com.moonligh.caseanalysis.infra.docparse.BoundingBox;

/**
 * 关键片段的材料来源定位（P0：可追溯，不做假置信度分）。
 */
@Data
public class EvidenceSource {

    private String attachmentId;

    /** 1-based 页/节号 */
    private Integer pageNo;

    private String elementId;

    private String chunkId;

    private String blockId;

    private BoundingBox bbox;

    private String rawText;

    private String textHash;

    /** EXACT_SPAN | EXACT_BLOCK | EXACT_ELEMENT | APPROXIMATE | PAGE_ONLY | UNRESOLVED */
    private String locationType;

    private String engine;

    private String modelVersion;

    /** TABLE | FORM | PAGE | CHUNK | UNKNOWN */
    private String evidenceType;
}
