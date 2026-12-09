package com.moonligh.caseanalysis.service.caseanalysis.quality;

import com.moonligh.caseanalysis.domain.caseanalysis.model.PendingCheck;
import com.moonligh.caseanalysis.domain.caseanalysis.model.CaseSyncSnapshot;
import java.util.List;
import java.util.Set;

interface ContractEvidenceExtractor {

    boolean supports(Set<ContractCapability> capabilities);

    List<EvidenceFact> extract(CaseSyncSnapshot sync);

    List<PendingCheck> pendingChecks(CaseSyncSnapshot sync, List<EvidenceFact> facts);
}
