package com.moonligh.caseanalysis.domain.caseanalysis.model;

import java.util.Map;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * 单次 AI 节点运行记录（快照 nodeRuns，环形保留最近 50）。
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class NodeRunRecord {

    private String runId;

    /** SYNC | ORGANIZE | DISPUTE | RESULTS */
    private String step;

    /** P03..P11 */
    private String promptNode;

    /** disputeId=x | tab=JUDGMENT */
    private String targetRef;

    /** QUEUED | RUNNING | SUCCEEDED | FAILED | SUPERSEDED | CANCELLED */
    private String status;

    private String queuedAt;
    private String startedAt;
    private String firstTokenAt;
    private String finishedAt;
    private Long elapsedMs;
    private Integer inputChars;
    private Integer outputChars;
    private Integer attempt;
    private Long timeoutBudgetMs;
    private Boolean cacheHit;
    private Boolean cancelled;
    private String failureCode;

    private String requestSentAt;
    private Integer inputTokens;
    private Integer outputTokens;
    private String modelName;
    private String deadlineExceededPhase;

    private String errorCode;

    private String errorMessage;

    /** 节点质量分 0–100；quality_json 仍写入 meta.quality */
    private Integer qualityScore;

    /** PENDING / PASSED / FAILED / NOT_APPLICABLE */
    private String qualityStatus;

    /** AnalysisDeadlineStatus name */
    private String deadlineStatus;

    /** 节点绑定的可用预算（ms） */
    private Long budgetMs;

    private Integer candidateFacts;

    private Integer includedFacts;

    private Map<String, Object> meta;
}
