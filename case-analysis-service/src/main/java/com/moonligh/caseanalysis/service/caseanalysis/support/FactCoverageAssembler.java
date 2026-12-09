package com.moonligh.caseanalysis.service.caseanalysis.support;

import com.moonligh.caseanalysis.domain.caseanalysis.ledger.InformationState;
import com.moonligh.caseanalysis.domain.caseanalysis.matter.EvidenceAnchor;
import com.moonligh.caseanalysis.domain.caseanalysis.model.CaseFact;
import com.moonligh.caseanalysis.domain.caseanalysis.model.CaseFactEvidenceRef;
import com.moonligh.caseanalysis.domain.caseanalysis.model.CaseOrganizeSnapshot;
import com.moonligh.caseanalysis.domain.caseanalysis.model.SourceRef;
import com.moonligh.caseanalysis.domain.caseanalysis.support.EvidenceState;
import com.moonligh.caseanalysis.domain.caseanalysis.support.FactCoverageItem;
import com.moonligh.caseanalysis.domain.caseanalysis.support.FactCoverageReport;
import com.moonligh.consult.framework.runtime.execution.PayloadDigest;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

/** P03 后把事实覆盖为确认/推断/冲突/缺失。 */
@Component
public class FactCoverageAssembler {

    public FactCoverageReport assemble(
            String revision,
            String snapshotId,
            List<FactCoverageItem> incoming) {
        List<FactCoverageItem> items = new ArrayList<>();
        if (incoming != null) {
            for (FactCoverageItem item : incoming) {
                items.add(normalize(item));
            }
        }
        return new FactCoverageReport(
                "fcr-" + UUID.randomUUID().toString().replace("-", "").substring(0, 12),
                revision == null ? "" : revision,
                snapshotId == null ? "" : snapshotId,
                items,
                "");
    }

    public FactCoverageReport assembleFromOrganize(
            String revision, String snapshotId, CaseOrganizeSnapshot snapshot) {
        List<FactCoverageItem> incoming = new ArrayList<>();
        if (snapshot != null && snapshot.getCaseFacts() != null) {
            for (CaseFact fact : snapshot.getCaseFacts()) {
                incoming.add(fromFact(fact));
            }
        }
        return assemble(revision, snapshotId, incoming);
    }

    static FactCoverageItem fromFact(CaseFact fact) {
        if (fact == null) {
            return new FactCoverageItem("", "", EvidenceState.MISSING, List.of(), "", "FACT_EVIDENCE_MISSING");
        }
        String factId = StringUtils.hasText(fact.getFactId()) ? fact.getFactId() : fact.getCaseFactId();
        return new FactCoverageItem(
                factId == null ? "" : factId,
                "",
                stateOf(fact),
                anchorsOf(fact),
                fact.getConflictGroupId(),
                "");
    }

    private static EvidenceState stateOf(CaseFact fact) {
        if (StringUtils.hasText(fact.getConflictGroupId())
                || "CONFLICTING".equalsIgnoreCase(fact.getStatus())
                || fact.getInformationState() == InformationState.CONTESTED) {
            return EvidenceState.CONFLICTED;
        }
        if (fact.getInformationState() == InformationState.MATERIAL_PROVEN
                || fact.getInformationState() == InformationState.USER_STATED
                || fact.getInformationState() == InformationState.LAWYER_CONFIRMED
                || "PROVEN".equalsIgnoreCase(fact.getStatus())) {
            return EvidenceState.CONFIRMED;
        }
        if (fact.getInformationState() == InformationState.INFERRED
                || "INFERRED".equalsIgnoreCase(fact.getStatus())
                || "AI".equalsIgnoreCase(fact.getSourceType())) {
            return EvidenceState.INFERRED;
        }
        return EvidenceState.MISSING;
    }

    private static List<EvidenceAnchor> anchorsOf(CaseFact fact) {
        List<EvidenceAnchor> anchors = new ArrayList<>();
        if (fact.getEvidenceRefs() != null) {
            for (CaseFactEvidenceRef ref : fact.getEvidenceRefs()) {
                if (ref == null || !StringUtils.hasText(ref.getAttachmentId())) {
                    continue;
                }
                anchors.add(new EvidenceAnchor(
                        ref.getAttachmentId(),
                        "1",
                        hashOf(ref.getQuote(), ref.getAttachmentId()),
                        ref.getPageNo(),
                        StringUtils.hasText(ref.getBlockId()) ? ref.getBlockId() : "b",
                        0,
                        0));
            }
        }
        if (fact.getSourceRefs() != null) {
            for (SourceRef ref : fact.getSourceRefs()) {
                if (ref == null || !StringUtils.hasText(ref.attachmentId())) {
                    continue;
                }
                anchors.add(new EvidenceAnchor(
                        ref.attachmentId(),
                        "1",
                        hashOf(ref.quote(), ref.attachmentId()),
                        ref.pageFrom(),
                        "src",
                        0,
                        0));
            }
        }
        return List.copyOf(anchors);
    }

    private static String hashOf(String quote, String fallback) {
        return PayloadDigest.sha256(quote == null || quote.isBlank() ? fallback : quote);
    }

    private static FactCoverageItem normalize(FactCoverageItem item) {
        if (item == null) {
            return new FactCoverageItem("", "", EvidenceState.MISSING, List.of(), "", "FACT_EVIDENCE_MISSING");
        }
        if (item.state() == EvidenceState.CONFLICTED || (item.conflictGroup() != null && !item.conflictGroup().isBlank())) {
            return new FactCoverageItem(
                    item.factId(),
                    item.elementId(),
                    EvidenceState.CONFLICTED,
                    item.anchors(),
                    item.conflictGroup(),
                    "FACT_CONFLICT_UNRESOLVED");
        }
        if (item.state() == EvidenceState.CONFIRMED && hasAnchor(item.anchors())) {
            return item;
        }
        if (item.state() == EvidenceState.INFERRED) {
            return item;
        }
        return new FactCoverageItem(
                item.factId(),
                item.elementId(),
                EvidenceState.MISSING,
                item.anchors(),
                item.conflictGroup(),
                "FACT_EVIDENCE_MISSING");
    }

    private static boolean hasAnchor(List<EvidenceAnchor> anchors) {
        return anchors != null && !anchors.isEmpty();
    }
}
