package com.moonligh.caseanalysis.analysis;

import java.util.LinkedHashMap;
import java.util.Map;

/** 节点运行终态。后到的 SUPERSEDED run 结果不可覆盖新版本。 */
public record RunOutcome(String status, String errorCode, String errorMessage, String outputRef, Map<String, Object> metrics) {

    public static RunOutcome succeeded(String outputRef, Map<String, Object> metrics) {
        return new RunOutcome("SUCCEEDED", null, null, outputRef, copy(metrics));
    }

    public static RunOutcome failed(String errorCode, String errorMessage) {
        return new RunOutcome("FAILED", errorCode, errorMessage, null, Map.of());
    }

    private static Map<String, Object> copy(Map<String, Object> metrics) {
        return metrics == null ? Map.of() : Map.copyOf(new LinkedHashMap<>(metrics));
    }
}
