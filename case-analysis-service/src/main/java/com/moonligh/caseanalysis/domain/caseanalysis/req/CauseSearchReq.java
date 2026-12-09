package com.moonligh.caseanalysis.domain.caseanalysis.req;

import lombok.Data;

/**
 * 案由库条件检索请求。
 */
@Data
public class CauseSearchReq {

    /** 关键词 */
    private String keyword;

    /** 可选层级 */
    private Integer levelNo;

    /** 可选父案由 code */
    private String parentCode;

    /** 是否仅叶子 */
    private Boolean leafOnly;

    /** 可选案情上下文，辅助排序 */
    private String factContext;

    /** 条数，默认 15 */
    private Integer limit;
}
