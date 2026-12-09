package com.moonligh.caseanalysis.domain.caseanalysis.model;

import lombok.Data;

/**
 * 附件关键片段（金额/日期/主体等护栏）+ 可选来源定位。
 */
@Data
public class AttachmentCriticalSnippet {

    /** 片段类型：AMOUNT | DATE | PARTY | CLAUSE | OTHER */
    private String type;

    /** 片段文本 */
    private String text;

    /** 所在页码（1-based）；与 source.pageNo 对齐时可冗余 */
    private Integer page;

    /** 材料来源 */
    private EvidenceSource source;

    /**
     * 识别质量标签（非法律可信度分）：GOOD | THIN | POOR | EMPTY | UNKNOWN
     */
    private String recognitionQuality;

    /**
     * 核验状态：UNVERIFIED | VERIFIED | CONFLICT（P0 默认 UNVERIFIED）
     */
    private String verificationStatus;
}
