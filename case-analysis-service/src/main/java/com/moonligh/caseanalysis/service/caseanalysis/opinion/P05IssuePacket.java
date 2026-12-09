package com.moonligh.caseanalysis.service.caseanalysis.opinion;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** 单争点最小充分分析包。 */
public record P05IssuePacket(
        String issueId,
        String title,
        String factBasis,
        List<Map<String, Object>> paymentConditions,
        List<String> pendingChecks,
        List<Map<String, Object>> authority,
        List<String> conclusionGuards,
        Map<String, Integer> outputContract) {

    public Map<String, Object> toMap() {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("issueId", issueId);
        m.put("title", title);
        m.put("factBasis", factBasis);
        m.put("paymentConditions", paymentConditions == null ? List.of() : paymentConditions);
        m.put("pendingChecks", pendingChecks == null ? List.of() : pendingChecks);
        m.put("authority", authority == null ? List.of() : authority);
        m.put("conclusionGuards", conclusionGuards == null ? List.of() : conclusionGuards);
        m.put("outputContract", outputContract == null ? Map.of() : outputContract);
        return m;
    }
}
