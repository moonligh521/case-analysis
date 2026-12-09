package com.moonligh.caseanalysis.service.caseanalysis.authority;

import com.moonligh.caseanalysis.service.caseanalysis.dispute.profile.ContractIssueType;
import java.util.List;

public record ResolvedIssueRule(
        ContractIssueType issueType,
        String ruleId,
        List<String> requiredEvidence,
        List<AuthorityCitation> citations,
        List<String> conclusionGuards) {}
