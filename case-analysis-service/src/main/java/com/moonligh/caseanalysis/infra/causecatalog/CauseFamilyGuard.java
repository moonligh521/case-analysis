package com.moonligh.caseanalysis.infra.causecatalog;

/**
 * 跨顶层大类纠偏门槛：证据打分只做案由名的字面匹配，无法表达主给付义务，
 * 因此价款科目里的字面串（如「技术服务费」）足以让另一个大类的案由得高分。
 * 当纠偏要跨越顶层大类时提高门槛，避免把方向正确的候选推翻。
 */
public final class CauseFamilyGuard {

    /** 跨大类纠偏所需的最低得分倍率。 */
    public static final double CROSS_FAMILY_SCORE_RATIO = 1.5;

    private CauseFamilyGuard() {
    }

    /**
     * 是否应拦下这次纠偏（拦下即保留 agentPick）。
     *
     * @param agentPick   模型候选（已 cap 到可自动落库层级）
     * @param agentScore  agentPick 在同一证据下的得分
     * @param chosen      证据最优候选
     * @param chosenScore chosen 的得分
     */
    public static boolean blocksCorrection(
            CaseCauseEntry agentPick,
            double agentScore,
            CaseCauseEntry chosen,
            double chosenScore,
            CaseCauseCatalog catalog) {
        if (agentPick == null || chosen == null) {
            return false;
        }
        // 同大类内纠偏（买卖→借款同属合同纠纷）属正常纠错，不加门槛
        if (familyRootId(agentPick, catalog) == familyRootId(chosen, catalog)) {
            return false;
        }
        // agentPick 自身拿不到有效分说明证据完全不支持它，此时纠偏不应受阻
        if (agentScore < CaseCauseSelector.MIN_SCORE) {
            return false;
        }
        return chosenScore < agentScore * CROSS_FAMILY_SCORE_RATIO;
    }

    /** 顶层大类标识：沿 parentId 上溯到最顶层条目的 id。 */
    static long familyRootId(CaseCauseEntry entry, CaseCauseCatalog catalog) {
        CaseCauseEntry cur = entry;
        int guard = 0;
        while (cur != null && cur.parentId() != null && catalog != null && guard++ < 16) {
            CaseCauseEntry parent = catalog.findById(cur.parentId()).orElse(null);
            if (parent == null) {
                break;
            }
            cur = parent;
        }
        return cur == null ? -1L : cur.id();
    }
}
