package com.moonligh.caseanalysis.service.caseanalysis.quality.p11;

import com.moonligh.caseanalysis.domain.caseanalysis.ledger.AnalysisElement;
import com.moonligh.caseanalysis.domain.caseanalysis.ledger.AnalysisIssue;
import com.moonligh.caseanalysis.domain.caseanalysis.ledger.AnalysisProposition;
import com.moonligh.caseanalysis.domain.caseanalysis.ledger.AuthorityRef;
import com.moonligh.caseanalysis.domain.caseanalysis.ledger.EvidenceMatrixRow;
import com.moonligh.caseanalysis.domain.caseanalysis.ledger.IssueConclusion;
import com.moonligh.caseanalysis.domain.caseanalysis.ledger.ResearchQuestion;
import com.moonligh.caseanalysis.domain.caseanalysis.model.CaseAnalysisResults;
import com.moonligh.caseanalysis.domain.caseanalysis.model.CaseFact;
import com.moonligh.caseanalysis.domain.caseanalysis.model.EvidenceRef;
import com.moonligh.caseanalysis.domain.caseanalysis.model.FactItem;
import com.moonligh.caseanalysis.domain.caseanalysis.model.ResultTabMeta;
import com.moonligh.caseanalysis.infra.caseanalysis.CaseAnalysisSessionDocument;
import java.util.List;
import java.util.Map;

/** Immutable view used by P11. Validators must never mutate the session or projection. */
public record P11ValidationContext(
        CaseAnalysisSessionDocument session,
        List<FactItem> facts,
        List<CaseFact> canonicalFacts,
        List<AnalysisProposition> propositions,
        List<AnalysisElement> elements,
        List<AnalysisIssue> issues,
        List<ResearchQuestion> researchQuestions,
        List<IssueConclusion> issueConclusions,
        List<AuthorityRef> verifiedRefs,
        List<AuthorityRef> allAuthorityRefs,
        List<EvidenceRef> evidence,
        List<EvidenceMatrixRow> evidenceMatrix,
        CaseAnalysisResults resultProjection,
        Map<String, ResultTabMeta> resultMeta,
        String factRevision,
        String issueRevision,
        String resultRevision) {

    public P11ValidationContext {
        facts = safe(facts);
        canonicalFacts = safe(canonicalFacts);
        propositions = safe(propositions);
        elements = safe(elements);
        issues = safe(issues);
        researchQuestions = safe(researchQuestions);
        issueConclusions = safe(issueConclusions);
        verifiedRefs = safe(verifiedRefs);
        allAuthorityRefs = safe(allAuthorityRefs);
        evidence = safe(evidence);
        evidenceMatrix = safe(evidenceMatrix);
        resultMeta = resultMeta == null ? Map.of() : Map.copyOf(resultMeta);
    }

    public static P11ValidationContext from(CaseAnalysisSessionDocument doc) {
        return from(doc, doc == null ? null : doc.getResults(), doc == null ? null : doc.getResultsMeta());
    }

    public static P11ValidationContext from(
            CaseAnalysisSessionDocument doc,
            CaseAnalysisResults resultProjection,
            Map<String, ResultTabMeta> resultMeta) {
        if (doc == null) {
            return new P11ValidationContext(
                    null, List.of(), List.of(), List.of(), List.of(), List.of(), List.of(), List.of(),
                    List.of(), List.of(), List.of(), List.of(), null, Map.of(), null, null, null);
        }
        var organize = doc.getOrganize();
        List<AuthorityRef> authorities = safe(doc.getAuthorityRefs());
        List<EvidenceRef> evidence = doc.getEvidenceSnapshot() == null
                ? List.of() : safe(doc.getEvidenceSnapshot().getEvidence());
        return new P11ValidationContext(
                doc,
                doc.getFactLedger(),
                organize == null ? List.of() : organize.getCaseFacts(),
                organize == null ? List.of() : organize.getPropositions(),
                organize == null ? List.of() : organize.getElements(),
                doc.getAnalysisIssues(),
                doc.getResearchQuestions(),
                doc.getIssueConclusions(),
                authorities.stream()
                        .filter(ref -> ref != null
                                && ref.getValidationStatus() == AuthorityRef.ValidationStatus.VERIFIED)
                        .toList(),
                authorities,
                evidence,
                doc.getEvidenceMatrix(),
                resultProjection,
                resultMeta,
                String.valueOf(doc.getFactRevision() == null ? 0L : doc.getFactRevision()),
                String.valueOf(doc.getIssueRevision() == null ? 0L : doc.getIssueRevision()),
                doc.getResultProjectionRevision());
    }

    private static <T> List<T> safe(List<T> values) {
        return values == null ? List.of() : List.copyOf(values);
    }
}
