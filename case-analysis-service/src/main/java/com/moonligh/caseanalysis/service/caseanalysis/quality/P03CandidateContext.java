package com.moonligh.caseanalysis.service.caseanalysis.quality;

import com.moonligh.caseanalysis.domain.caseanalysis.model.PendingCheck;
import java.util.List;

/** P03 模型候选准入上下文：displayedFacts 必须是去重后的最终展示事实。 */
public record P03CandidateContext(
        String syncSummary,
        List<String> displayedFacts,
        List<EvidenceFact> ledgerFacts,
        List<PendingCheck> deterministicChecks,
        String court,
        String judge,
        String caseNo,
        String causeOfAction) {

    public static P03CandidateContext empty() {
        return new P03CandidateContext(null, List.of(), List.of(), List.of(), null, null, null, null);
    }
}
