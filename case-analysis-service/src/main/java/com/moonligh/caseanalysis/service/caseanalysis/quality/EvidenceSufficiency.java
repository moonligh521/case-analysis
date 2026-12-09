package com.moonligh.caseanalysis.service.caseanalysis.quality;

/** 证据缺口覆盖判定：仅结构化原子事实可视为 PRESENT。 */
enum EvidenceSufficiency {
    PRESENT,
    CONDITION_ONLY,
    MENTION_ONLY,
    MISSING
}
