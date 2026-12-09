package com.moonligh.caseanalysis.domain.caseanalysis.res;

import lombok.Data;

/**
 * 单条争议焦点阐述重生成响应。
 */
@Data
public class DisputeItemRegenRes {

    private String runId;

    private String disputeId;

    /** GENERATING */
    private String descriptionStatus;
}
