package com.moonligh.caseanalysis.service.caseanalysis.quality;

import com.moonligh.caseanalysis.domain.caseanalysis.model.ContractPaymentPhase;
import com.moonligh.caseanalysis.domain.caseanalysis.model.PendingCheck;
import java.util.List;
import java.util.Set;

public record P03EvidenceLedger(
        List<ContractPaymentPhase> paymentPhases,
        List<EvidenceFact> confirmedFacts,
        List<PendingCheck> deterministicPendingCheckItems,
        String evidenceHash,
        Set<ContractCapability> capabilities) {

    /** @deprecated 使用 {@link #deterministicPendingCheckItems()} 并通过 {@link PendingCheckMerger#toLegacyDisplay} 投影。 */
    public List<String> deterministicPendingChecks() {
        return PendingCheckMerger.toLegacyDisplay(deterministicPendingCheckItems);
    }

    public boolean hasPaymentPlan() {
        return paymentPhases != null && !paymentPhases.isEmpty();
    }

    public long riskCount() {
        if (confirmedFacts == null) {
            return 0;
        }
        return confirmedFacts.stream().filter(f -> "RISK".equals(f.status())).count();
    }
}
