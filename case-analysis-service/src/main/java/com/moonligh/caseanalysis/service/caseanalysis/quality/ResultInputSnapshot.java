package com.moonligh.caseanalysis.service.caseanalysis.quality;

import com.moonligh.caseanalysis.domain.caseanalysis.model.CaseDisputeItem;
import com.moonligh.caseanalysis.domain.caseanalysis.model.ContractPaymentPhase;
import java.util.List;
import java.util.Map;

/**
 * P06–P10 成果上下文输入快照。字段 map 供 assembler 裁剪；结构化列表供分片规划。
 */
public record ResultInputSnapshot(
        String inputRevision,
        Map<String, String> fields,
        List<String> factIds,
        List<String> sourceIds,
        List<ContractPaymentPhase> paymentPhases,
        List<CaseDisputeItem> disputes,
        List<String> criticalFacts,
        List<String> evidenceAnchors,
        List<String> verifiedLaws,
        List<String> caseSummaries,
        List<AttachmentSlice> attachments,
        List<String> pendingChecks) {

    public ResultInputSnapshot {
        fields = fields == null ? Map.of() : Map.copyOf(fields);
        factIds = factIds == null ? List.of() : List.copyOf(factIds);
        sourceIds = sourceIds == null ? List.of() : List.copyOf(sourceIds);
        paymentPhases = paymentPhases == null ? List.of() : List.copyOf(paymentPhases);
        disputes = disputes == null ? List.of() : List.copyOf(disputes);
        criticalFacts = criticalFacts == null ? List.of() : List.copyOf(criticalFacts);
        evidenceAnchors = evidenceAnchors == null ? List.of() : List.copyOf(evidenceAnchors);
        verifiedLaws = verifiedLaws == null ? List.of() : List.copyOf(verifiedLaws);
        caseSummaries = caseSummaries == null ? List.of() : List.copyOf(caseSummaries);
        attachments = attachments == null ? List.of() : List.copyOf(attachments);
        pendingChecks = pendingChecks == null ? List.of() : List.copyOf(pendingChecks);
    }

    public record AttachmentSlice(
            String attachmentId, String fileName, String classification, String ledgerSummary) {}
}
