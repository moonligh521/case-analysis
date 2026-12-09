package com.moonligh.caseanalysis.service.caseanalysis.quality;

/**
 * P11 问题处置：决定同步补丁、单次重生成，还是仅降级展示（禁止无效 auto-repair）。
 */
public enum QualityIssueDisposition {
    /** 内存/同 revision 清除非法引用等机械修复 */
    PATCH,
    /** 仅对应成果节点最多自动重跑一次 */
    REGENERATE_ONCE,
    /** 缺外部材料：待补证，禁止 repair */
    EXTERNAL_EVIDENCE,
    /** 精确条文/检索缺口：待精确取条，禁止 repair */
    RETRIEVAL_GAP,
    /** 主体名称待核，禁止 repair */
    IDENTITY_PENDING_VERIFY,
    /** 转人工复核 */
    HUMAN_VERIFY
}
