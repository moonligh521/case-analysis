package com.moonligh.caseanalysis.domain.caseanalysis.enterprise;

/** 统一事实/证据/要件状态，所有场景共用。 */
public enum KnowledgeStatus {
    CONFIRMED,
    /** 已确认字段组合支持材料事实，不等于法律事实已证明。 */
    MATERIAL_SUPPORTED,
    /** 材料已引用但证明关系/定位未核验，不得当作已证实。 */
    PENDING_VERIFY,
    CLAIMED,
    INFERRED,
    CONFLICTED,
    MISSING
}
