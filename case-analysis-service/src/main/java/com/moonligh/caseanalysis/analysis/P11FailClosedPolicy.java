package com.moonligh.caseanalysis.analysis;

/**
 * P11 失败关闭：任一 BLOCK 即为 BLOCKED，禁止降级为警告放行。
 */
public final class P11FailClosedPolicy {

    public static final String BLOCKED = "BLOCKED";
    public static final String PASSED_WITH_WARNINGS = "PASSED_WITH_WARNINGS";
    public static final String PASSED = "PASSED";

    private P11FailClosedPolicy() {}

    public static String status(boolean hasBlock, boolean hasWarn) {
        if (hasBlock) {
            return BLOCKED;
        }
        if (hasWarn) {
            return PASSED_WITH_WARNINGS;
        }
        return PASSED;
    }

    public static boolean isBlocked(String status) {
        return BLOCKED.equals(status);
    }
}
