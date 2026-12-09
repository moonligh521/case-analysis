package com.moonligh.caseanalysis.service.caseanalysis.quality;

import com.moonligh.caseanalysis.domain.caseanalysis.enums.PaymentConditionStatus;
import java.util.List;
import java.util.Map;

/** P08/P09 单次模型调用的分片上下文。 */
public record ResultShard(
        String shardId,
        String groupKey,
        String payload,
        int estimatedChars,
        List<String> phaseNos,
        List<String> issueIds,
        Map<String, PaymentConditionStatus> conditionStatuses,
        List<String> attachmentIds) {

    public ResultShard {
        shardId = shardId == null ? "" : shardId;
        groupKey = groupKey == null ? "" : groupKey;
        payload = payload == null ? "" : payload;
        phaseNos = phaseNos == null ? List.of() : List.copyOf(phaseNos);
        issueIds = issueIds == null ? List.of() : List.copyOf(issueIds);
        conditionStatuses = conditionStatuses == null ? Map.of() : Map.copyOf(conditionStatuses);
        attachmentIds = attachmentIds == null ? List.of() : List.copyOf(attachmentIds);
        if (estimatedChars <= 0) {
            estimatedChars = payload.length();
        }
    }
}
