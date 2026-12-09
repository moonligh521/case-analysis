package com.moonligh.caseanalysis.service.caseanalysis.retrieval;

/**
 * P05 检索闭环状态。仅 {@link #CLOSED} 允许下游引用；
 * {@link #NO_CITABLE_LAW}/{@link #NO_ANALOGOUS_CASE} 可作为真实的质量通过空结果。
 */
public enum RetrievalClosureStatus {
    CLOSED,
    NO_CITABLE_LAW,
    NO_ANALOGOUS_CASE,
    FAILED;

    public boolean allowsCitation() {
        return this == CLOSED;
    }

    public boolean isLegitimateEmpty() {
        return this == NO_CITABLE_LAW || this == NO_ANALOGOUS_CASE;
    }
}
