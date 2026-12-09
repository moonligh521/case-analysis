package com.moonligh.caseanalysis.service.caseanalysis.retrieval;

/**
 * 检索命中生命周期：候选 → 身份验证 → 内容验证 → 快照冻结 → 成果消费 → 终检。
 * <p>禁止使用覆盖多阶段的笼统状态（如 CITABLE_FOR_P07）。
 */
public enum RetrievalHitLifecycle {
    RETRIEVED,
    VERIFIED_IDENTITY,
    VERIFIED_CONTENT,
    /** @deprecated 兼容旧快照；等同 {@link #VERIFIED_CONTENT} */
    @Deprecated
    VERIFIED,
    SNAPSHOT_FROZEN,
    CONSUMED_BY_TAB,
    /** @deprecated 兼容旧快照；等同 {@link #CONSUMED_BY_TAB} */
    @Deprecated
    CONSUMED,
    FINAL_VALIDATED,
    NO_CITABLE_LAW,
    NO_ANALOGOUS_CASE,
    RETRIEVAL_FAILED
}
