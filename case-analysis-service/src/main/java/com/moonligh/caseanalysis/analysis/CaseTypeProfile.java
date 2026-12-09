package com.moonligh.caseanalysis.analysis;

/**
 * 合同 / 侵权 / 混合 / 未解析 Profile。付款计划门禁只对 CONTRACT 强制，不放宽到 TORT。
 */
public enum CaseTypeProfile {
    CONTRACT,
    TORT,
    MIXED,
    UNRESOLVED;

    public boolean requiresPaymentPlan() {
        return this == CONTRACT;
    }

    public static CaseTypeProfile resolve(String causeOfAction) {
        boolean contract = matchesContract(causeOfAction);
        boolean tort = matchesTort(causeOfAction);
        if (contract && tort) {
            return MIXED;
        }
        if (contract) {
            return CONTRACT;
        }
        if (tort) {
            return TORT;
        }
        return UNRESOLVED;
    }

    public static boolean matchesContract(String causeOfAction) {
        return containsAny(causeOfAction, "合同", "买卖", "承揽", "服务");
    }

    public static boolean matchesTort(String causeOfAction) {
        return containsAny(
                causeOfAction,
                "侵权",
                "交通事故",
                "人身损害",
                "产品责任",
                "医疗损害",
                "环境污染",
                "安全保障",
                "生命权",
                "健康权",
                "身体权");
    }

    private static boolean containsAny(String causeOfAction, String... tokens) {
        String cause = causeOfAction == null ? "" : causeOfAction;
        for (String token : tokens) {
            if (cause.contains(token)) {
                return true;
            }
        }
        return false;
    }
}
