package com.moonligh.caseanalysis.service.caseanalysis.support;

import com.moonligh.caseanalysis.domain.caseanalysis.ledger.AuthorityRef;
import com.moonligh.caseanalysis.domain.caseanalysis.ledger.IssueConclusion;
import com.moonligh.caseanalysis.domain.caseanalysis.matter.MatterRef;
import com.moonligh.caseanalysis.domain.caseanalysis.support.ClaimCertainty;
import com.moonligh.caseanalysis.domain.caseanalysis.support.ClaimSupportContract;
import com.moonligh.caseanalysis.domain.caseanalysis.support.ContractValidation;
import com.moonligh.caseanalysis.domain.caseanalysis.support.FactCoverageItem;
import com.moonligh.caseanalysis.domain.caseanalysis.support.SupportEdge;
import com.moonligh.caseanalysis.domain.caseanalysis.support.SupportRelation;
import com.moonligh.caseanalysis.infra.caseanalysis.CaseAnalysisSessionDocument;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

/** P05 后根据结论、覆盖报告和法源边生成命题支持契约。 */
@Component
public class ClaimSupportContractAssembler {

    private final ClaimSupportContractValidator validator;

    public ClaimSupportContractAssembler() {
        this(new ClaimSupportContractValidator());
    }

    public ClaimSupportContractAssembler(ClaimSupportContractValidator validator) {
        this.validator = validator == null ? new ClaimSupportContractValidator() : validator;
    }

    public List<ClaimSupportContract> assemble(CaseAnalysisSessionDocument doc) {
        if (doc == null || doc.getIssueConclusions() == null || doc.getIssueConclusions().isEmpty()) {
            return List.of();
        }
        List<FactCoverageItem> coverage = doc.getFactCoverageReport() == null
                ? List.of()
                : doc.getFactCoverageReport().items();
        MatterRef matter = matterOf(doc);
        Instant at = Instant.parse("2024-06-01T00:00:00Z");
        List<ClaimSupportContract> out = new ArrayList<>();
        int index = 0;
        for (IssueConclusion conclusion : doc.getIssueConclusions()) {
            if (conclusion == null) {
                continue;
            }
            index++;
            ClaimSupportContract raw = new ClaimSupportContract(
                    "csc-" + (StringUtils.hasText(conclusion.getConclusionId())
                            ? conclusion.getConclusionId()
                            : index),
                    matter,
                    doc.getSessionId(),
                    conclusion.getRevision() == null ? "" : conclusion.getRevision(),
                    snapshotId(doc),
                    StringUtils.hasText(conclusion.getIssueId()) ? conclusion.getIssueId() : "claim-" + index,
                    conclusion.getConclusion() == null ? "" : conclusion.getConclusion(),
                    certaintyOf(conclusion),
                    conclusion.getSupportingElementIds(),
                    conclusion.getEstablishedFactIds(),
                    authorityEdges(conclusion.getAuthorityRefs(), doc, false),
                    authorityEdges(conclusion.getCounterAuthorityRefs(), doc, true),
                    conclusion.getConditions(),
                    at,
                    ContractValidation.PASS,
                    "bundle-session",
                    "");
            out.add(validator.validate(raw, coverage));
        }
        return List.copyOf(out);
    }

    static MatterRef matterOf(CaseAnalysisSessionDocument doc) {
        String tenant = StringUtils.hasText(doc.getTenantId()) ? doc.getTenantId() : "demo-tenant";
        if (StringUtils.hasText(doc.getMatterId())) {
            return MatterRef.of(tenant, doc.getMatterId());
        }
        return MatterRef.legacy(tenant, doc.getSessionId() == null ? "session" : doc.getSessionId());
    }

    private static String snapshotId(CaseAnalysisSessionDocument doc) {
        if (doc.getFactCoverageReport() != null && StringUtils.hasText(doc.getFactCoverageReport().snapshotId())) {
            return doc.getFactCoverageReport().snapshotId();
        }
        return doc.getSessionId() == null ? "" : doc.getSessionId() + "-snap";
    }

    private static ClaimCertainty certaintyOf(IssueConclusion conclusion) {
        if (conclusion.getConclusionType() == null) {
            return ClaimCertainty.INSUFFICIENT_EVIDENCE;
        }
        return switch (conclusion.getConclusionType()) {
            case SUPPORTIVE, ADVERSE -> ClaimCertainty.DETERMINATE;
            case CONDITIONAL -> ClaimCertainty.CONDITIONAL;
            case UNDETERMINED -> ClaimCertainty.INSUFFICIENT_EVIDENCE;
        };
    }

    private static List<SupportEdge> authorityEdges(
            List<String> ids, CaseAnalysisSessionDocument doc, boolean counter) {
        if (ids == null || ids.isEmpty()) {
            return List.of();
        }
        List<SupportEdge> edges = new ArrayList<>();
        for (String id : ids) {
            if (!StringUtils.hasText(id)) {
                continue;
            }
            AuthorityRef ref = findAuthority(doc, id);
            SupportRelation relation;
            if (counter) {
                relation = SupportRelation.CONTRADICTS;
            } else if (ref != null && ref.getPropositionSupport() == AuthorityRef.PropositionSupport.PARTIAL) {
                relation = SupportRelation.PARTIALLY_SUPPORTS;
            } else if (ref != null && ref.getPropositionSupport() == AuthorityRef.PropositionSupport.UNSUPPORTED) {
                relation = SupportRelation.LIMITS;
            } else {
                relation = SupportRelation.SUPPORTS;
            }
            edges.add(new SupportEdge(id, relation, ""));
        }
        return List.copyOf(edges);
    }

    private static AuthorityRef findAuthority(CaseAnalysisSessionDocument doc, String id) {
        if (doc.getAuthorityRefs() == null) {
            return null;
        }
        for (AuthorityRef ref : doc.getAuthorityRefs()) {
            if (ref == null) {
                continue;
            }
            if (id.equals(ref.getRetrievalHitId()) || id.equals(ref.getAuthorityId())) {
                return ref;
            }
        }
        return null;
    }
}
