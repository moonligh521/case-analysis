package com.moonligh.caseanalysis.domain.caseanalysis.model;

import lombok.Data;

/**
 * 未进入 body 的成功页一行索引。
 */
@Data
public class AttachmentPageIndexLine {

    /** 页码（1-based） */
    private Integer page;

    /** 该页一行摘要（未进入 body 时供索引） */
    private String line;
}
