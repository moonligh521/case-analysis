package com.moonligh.caseanalysis.domain.caseanalysis.support;

import com.moonligh.caseanalysis.domain.caseanalysis.matter.MatterRef;
import com.moonligh.consult.framework.runtime.execution.PayloadDigest;
import java.time.Instant;
import java.util.List;

public record ClaimSupportContract(
        String contractId,
        MatterRef matter,
        String sessionId,
        String revision,
        String snapshotId,
        String claimId,
        String claimText,
        ClaimCertainty certainty,
        List<String> propositionIds,
        List<String> factIds,
        List<SupportEdge> authorityEdges,
        List<SupportEdge> counterAuthorityEdges,
        List<String> assumptions,
        Instant applicabilityAt,
        ContractValidation validation,
        String ruleBundleId,
        String canonicalHash) {

    public ClaimSupportContract {
        propositionIds = propositionIds == null ? List.of() : List.copyOf(propositionIds);
        factIds = factIds == null ? List.of() : List.copyOf(factIds);
        authorityEdges = authorityEdges == null ? List.of() : List.copyOf(authorityEdges);
        counterAuthorityEdges = counterAuthorityEdges == null ? List.of() : List.copyOf(counterAuthorityEdges);
        assumptions = assumptions == null ? List.of() : List.copyOf(assumptions);
        if (canonicalHash == null || canonicalHash.isBlank()) {
            canonicalHash = PayloadDigest.sha256(contractId, sessionId, revision, claimId, String.valueOf(validation));
        }
    }
}
