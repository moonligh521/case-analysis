package com.moonligh.caseanalysis.analysis;

/** 单个结果 Tab 的终态。judgment/lawApply 允许合法 NO_DATA。 */
public record TabResult(
        String tabCode,
        String status,
        String errorCode,
        String errorMessage,
        String sourceFactRevision,
        String outputRef) {

    public static final String GENERATING = "GENERATING";
    public static final String COMPLETED = "COMPLETED";
    public static final String NO_DATA = "NO_DATA";
    public static final String FAILED = "FAILED";
    public static final String FAILED_TECHNICAL = "FAILED_TECHNICAL";
    public static final String BLOCKED = "BLOCKED";

    public static TabResult completed(String tabCode) {
        return completed(tabCode, tabCode);
    }

    public static TabResult completed(String tabCode, String outputRef) {
        return new TabResult(tabCode, COMPLETED, null, null, null, outputRef);
    }

    public static TabResult noData(String tabCode) {
        return new TabResult(tabCode, NO_DATA, null, null, null, null);
    }

    public static TabResult failed(String tabCode, String errorCode) {
        return new TabResult(tabCode, FAILED, errorCode, null, null, null);
    }

    public static TabResult blocked(String tabCode) {
        return new TabResult(tabCode, BLOCKED, null, null, null, null);
    }
}
