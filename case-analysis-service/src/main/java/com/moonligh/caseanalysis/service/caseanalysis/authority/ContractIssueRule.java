package com.moonligh.caseanalysis.service.caseanalysis.authority;

import com.moonligh.caseanalysis.service.caseanalysis.dispute.profile.ContractIssueType;
import java.util.List;

public record ContractIssueRule(
        String ruleId,
        String contractType,
        ContractIssueType issueType,
        List<String> requiredEvidence,
        List<String> authorityArticleIds,
        List<String> conclusionGuards,
        String ruleVersion,
        boolean enabled) {}
