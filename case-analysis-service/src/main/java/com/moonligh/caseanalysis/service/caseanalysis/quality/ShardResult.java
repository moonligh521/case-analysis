package com.moonligh.caseanalysis.service.caseanalysis.quality;

import com.moonligh.caseanalysis.domain.caseanalysis.enums.PaymentConditionStatus;
import java.util.List;
import java.util.Map;

/** 单个分片执行结果。失败时 {@link #success()} 为 false。 */
public record ShardResult(
        String shardId,
        boolean success,
        String rawJson,
        List<Map<String, Object>> sections,
        List<Map<String, Object>> existingEvidence,
        List<Map<String, Object>> toCollectEvidence,
        Map<String, PaymentConditionStatus> conditionStatuses,
        String errorMessage,
        int attempts) {

    public ShardResult {
        shardId = shardId == null ? "" : shardId;
        rawJson = rawJson == null ? "" : rawJson;
        sections = sections == null ? List.of() : List.copyOf(sections);
        existingEvidence = existingEvidence == null ? List.of() : List.copyOf(existingEvidence);
        toCollectEvidence = toCollectEvidence == null ? List.of() : List.copyOf(toCollectEvidence);
        conditionStatuses = conditionStatuses == null ? Map.of() : Map.copyOf(conditionStatuses);
        errorMessage = errorMessage == null ? "" : errorMessage;
    }

    public static ShardResult ok(
            String shardId,
            String rawJson,
            List<Map<String, Object>> sections,
            Map<String, PaymentConditionStatus> statuses,
            int attempts) {
        return new ShardResult(shardId, true, rawJson, sections, List.of(), List.of(), statuses, "", attempts);
    }

    public static ShardResult evidenceOk(
            String shardId,
            String rawJson,
            List<Map<String, Object>> existing,
            List<Map<String, Object>> toCollect,
            int attempts) {
        return new ShardResult(
                shardId, true, rawJson, List.of(), existing, toCollect, Map.of(), "", attempts);
    }

    public static ShardResult failed(String shardId, String message, int attempts) {
        return new ShardResult(shardId, false, "", List.of(), List.of(), List.of(), Map.of(), message, attempts);
    }
}
