package com.moonligh.caseanalysis.service.caseanalysis.quality;

import com.moonligh.caseanalysis.domain.caseanalysis.enums.PaymentConditionStatus;
import com.moonligh.caseanalysis.domain.caseanalysis.model.CaseAnalysisResults;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.springframework.stereotype.Component;

/**
 * P08 分片合并：只合并内容，禁止把任一片的 {@code UNPROVEN/CONFLICTED} 升级为更乐观状态。
 */
@Component
public class OpinionShardMerger {

    public CaseAnalysisResults.OpinionBlock merge(List<ShardResult> shards) {
        CaseAnalysisResults.OpinionBlock block = new CaseAnalysisResults.OpinionBlock();
        block.setTitle("法律意见");
        List<Map<String, Object>> sections = new ArrayList<>();
        Map<String, PaymentConditionStatus> mergedStatuses = new LinkedHashMap<>();
        Set<String> sourceIds = new LinkedHashSet<>();
        if (shards != null) {
            for (ShardResult shard : shards) {
                if (shard == null || !shard.success()) {
                    throw new IllegalStateException(
                            "OPINION_MERGE_FAILED: " + (shard == null ? "null" : shard.errorMessage()));
                }
                if (shard.sections() != null) {
                    for (Map<String, Object> section : shard.sections()) {
                        if (section != null) {
                            sections.add(new LinkedHashMap<>(section));
                        }
                    }
                }
                if (sections.isEmpty() && shard.rawJson() != null && !shard.rawJson().isBlank()) {
                    Map<String, Object> section = new LinkedHashMap<>();
                    section.put("heading", shard.shardId());
                    section.put("body", shard.rawJson());
                    sections.add(section);
                }
                mergeStatuses(mergedStatuses, shard.conditionStatuses());
            }
        }
        if (!mergedStatuses.isEmpty()) {
            Map<String, Object> statusSection = new LinkedHashMap<>();
            statusSection.put("heading", "paymentConditionStatuses");
            Map<String, String> asText = new LinkedHashMap<>();
            mergedStatuses.forEach((k, v) -> asText.put(k, v.name()));
            statusSection.put("conditionStatuses", asText);
            sections.add(0, statusSection);
        }
        block.setSections(sections);
        block.setSourceIds(new ArrayList<>(sourceIds));
        return block;
    }

    /** 合并两态时取更严格者；永不把 UNPROVEN/CONFLICTED 升级为 CONDITION_PROVEN。 */
    public PaymentConditionStatus mergeConditionStatus(PaymentConditionStatus left, PaymentConditionStatus right) {
        if (left == null) {
            return right;
        }
        if (right == null) {
            return left;
        }
        return severity(left) >= severity(right) ? left : right;
    }

    public Map<String, PaymentConditionStatus> mergeStatuses(
            Map<String, PaymentConditionStatus> into, Map<String, PaymentConditionStatus> incoming) {
        if (incoming == null || incoming.isEmpty()) {
            return into;
        }
        for (Map.Entry<String, PaymentConditionStatus> e : incoming.entrySet()) {
            if (e.getKey() == null || e.getValue() == null) {
                continue;
            }
            into.merge(e.getKey(), e.getValue(), this::mergeConditionStatus);
        }
        return into;
    }

    private static int severity(PaymentConditionStatus status) {
        return switch (status) {
            case CONFLICTED -> 4;
            case UNPROVEN -> 3;
            case CLAUSE_CONFIRMED -> 2;
            case CONDITION_PROVEN -> 1;
        };
    }
}
