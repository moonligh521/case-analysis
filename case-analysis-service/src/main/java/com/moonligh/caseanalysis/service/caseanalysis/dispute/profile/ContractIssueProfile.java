package com.moonligh.caseanalysis.service.caseanalysis.dispute.profile;

import java.util.List;
import java.util.Set;

/**
 * 合同争点画像：只描述“问题存在”与证据状态，不把 UNPROVEN 写成既成。
 */
public record ContractIssueProfile(
        String profileId,
        String contractType,
        Set<ContractIssueType> issueTypes,
        List<PaymentConditionProfile> paymentConditions,
        Set<EvidenceStatus> evidenceStatuses,
        Set<String> pendingCheckIds,
        List<FactAnchor> factAnchors,
        boolean specialResearchRequired) {

    public static ContractIssueProfile empty(String profileId) {
        return new ContractIssueProfile(
                profileId,
                "GENERAL_CONTRACT",
                Set.of(),
                List.of(),
                Set.of(),
                Set.of(),
                List.of(),
                false);
    }
}
