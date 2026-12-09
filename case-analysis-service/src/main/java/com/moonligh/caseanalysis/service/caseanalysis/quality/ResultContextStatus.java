package com.moonligh.caseanalysis.service.caseanalysis.quality;

/** 成果上下文组装结果状态。{@link #NEEDS_SHARDING} 时不得调用模型。 */
public enum ResultContextStatus {
    READY,
    NEEDS_SHARDING
}
