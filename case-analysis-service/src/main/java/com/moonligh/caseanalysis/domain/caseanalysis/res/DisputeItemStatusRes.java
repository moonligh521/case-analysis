package com.moonligh.caseanalysis.domain.caseanalysis.res;

import lombok.Data;

/**
 * 单条争议焦点阐述状态轮询响应。
 */
@Data
public class DisputeItemStatusRes {

    private String runId;

    private String disputeId;

    /** EMPTY | GENERATING | READY | FAILED */
    private String descriptionStatus;

    private String elaboration;

    private String descriptionMessage;

    /** FAILED 时为 true，可再次 regen */
    private Boolean retryable;
}
