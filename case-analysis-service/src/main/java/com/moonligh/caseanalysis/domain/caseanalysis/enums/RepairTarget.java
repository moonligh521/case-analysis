package com.moonligh.caseanalysis.domain.caseanalysis.enums;

/** P11 关键缺陷定向修复范围。 */
public enum RepairTarget {
    /** P03 及下游（含 P04–P10）。 */
    P03_AND_DOWNSTREAM,
    /** P02 及下游。 */
    P02_AND_DOWNSTREAM,
    /** P05 及受影响成果 Tab。 */
    P05_AND_AFFECTED_TABS,
    /** 仅 P09。 */
    P09_ONLY,
    /** 仅 P10。 */
    P10_ONLY,
    /** 仅失败的成果 Tab。 */
    FAILED_TAB_ONLY,
    /** 仅受影响的成果 Tab（如空壳）。 */
    AFFECTED_TAB_ONLY,
    /** 仅 P01 OCR/关键字段。 */
    P01_ONLY,
    /** revision 不一致：按受影响 Tab 重对齐。 */
    REVISION_REALIGN,
    /** 必须人工处理，禁止自动重跑。 */
    MANUAL_REQUIRED
}
