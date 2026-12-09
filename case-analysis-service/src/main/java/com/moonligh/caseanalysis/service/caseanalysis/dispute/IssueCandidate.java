package com.moonligh.caseanalysis.service.caseanalysis.dispute;

import java.util.List;

/**
 * P04 争点候选：规则工厂产出，模型仅可合并措辞，不得发明无来源 factIds。
 */
public record IssueCandidate(
        String issueCode,
        List<String> factIds,
        List<String> paymentPhaseNos,
        int priority,
        List<String> openConditions) {

    public IssueCandidate {
        issueCode = issueCode == null ? "" : issueCode.trim();
        factIds = factIds == null ? List.of() : List.copyOf(factIds);
        paymentPhaseNos = paymentPhaseNos == null ? List.of() : List.copyOf(paymentPhaseNos);
        openConditions = openConditions == null ? List.of() : List.copyOf(openConditions);
    }
}
