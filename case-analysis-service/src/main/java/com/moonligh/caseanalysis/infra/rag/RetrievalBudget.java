package com.moonligh.caseanalysis.infra.rag;

/**
 * 检索预算：争议层 P05 在重排后硬截断，并关掉历史法/同院补检。
 * 成果层仍走 DualPath 默认路径（含合并倍数与同院）。
 */
public record RetrievalBudget(
        int statuteKeep,
        int caseKeep,
        boolean historicalStatuteSupplement,
        boolean sameCourtCases) {

    public static final int DISPUTE_STATUTE_KEEP = 4;
    public static final int DISPUTE_CASE_KEEP = 3;

    public static RetrievalBudget disputeElaborate() {
        return new RetrievalBudget(DISPUTE_STATUTE_KEEP, DISPUTE_CASE_KEEP, false, false);
    }
}
