package com.moonligh.caseanalysis.domain.caseanalysis.model;

import java.time.LocalDateTime;
import lombok.Data;

/** 法规候选到可引用条文的持久化任务；供同步补全和后续 repair job 共用。 */
@Data
public class StatuteResolutionTask {
    private String taskId;
    private String retrievalRunId;
    private String planId;
    private String candidateHitId;
    private String lawName;
    private String articleNo;
    private String state;
    /**
     * 可引用状态机，和 state（调度状态）分离，兼容历史 EXACT_ARTICLE_RESOLVED 数据：
     * CANDIDATE → CONTENT_RESOLVED → AUTHORITY_VALIDATED → ISSUE_RELEVANCE_VALIDATED → CITABLE_FOR_P07。
     */
    private String citationState = "CANDIDATE";
    private Integer attempt;
    private Integer maxAttempts;
    private String lastTool;
    private String lastErrorCode;
    /** 计划法规 query，供 get_law_list Fulltext 与相关性校验，不能用法规名本身替代。 */
    private String statuteQuery;
    private String issueTitle;
    private String issueId;
    private String idempotencyKey;
    private LocalDateTime nextRetryAt;
    private Long backoffMs;
    private String effectiveness;
    private LocalDateTime createdAt;
    private LocalDateTime updatedAt;
}
