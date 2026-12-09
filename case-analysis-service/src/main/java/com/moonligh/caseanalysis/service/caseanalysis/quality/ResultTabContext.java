package com.moonligh.caseanalysis.service.caseanalysis.quality;

import java.util.List;

/**
 * {@link ResultContextAssembler} 输出：payload 与审计字段；超预算不可裁剪时为 {@link ResultContextStatus#NEEDS_SHARDING}。
 */
public record ResultTabContext(
        ResultContextStatus status,
        String payload,
        int inputChars,
        List<String> includedFactIds,
        List<String> includedSourceIds,
        List<String> trimmedRecords) {

    public ResultTabContext {
        status = status == null ? ResultContextStatus.READY : status;
        payload = payload == null ? "" : payload;
        includedFactIds = includedFactIds == null ? List.of() : List.copyOf(includedFactIds);
        includedSourceIds = includedSourceIds == null ? List.of() : List.copyOf(includedSourceIds);
        trimmedRecords = trimmedRecords == null ? List.of() : List.copyOf(trimmedRecords);
    }

    public boolean needsSharding() {
        return status == ResultContextStatus.NEEDS_SHARDING;
    }

    public static ResultTabContext ready(
            String payload,
            int inputChars,
            List<String> factIds,
            List<String> sourceIds,
            List<String> trimmed) {
        return new ResultTabContext(ResultContextStatus.READY, payload, inputChars, factIds, sourceIds, trimmed);
    }

    public static ResultTabContext needsSharding(
            String payload,
            int inputChars,
            List<String> factIds,
            List<String> sourceIds,
            List<String> trimmed) {
        return new ResultTabContext(
                ResultContextStatus.NEEDS_SHARDING, payload, inputChars, factIds, sourceIds, trimmed);
    }
}
