package com.moonligh.caseanalysis.service.caseanalysis.goldset;

import com.moonligh.caseanalysis.domain.caseanalysis.ledger.AnalysisElement;
import com.moonligh.caseanalysis.domain.caseanalysis.ledger.AnalysisIssue;
import com.moonligh.caseanalysis.domain.caseanalysis.ledger.AnalysisProposition;
import com.moonligh.caseanalysis.domain.caseanalysis.ledger.AuthorityRef;
import com.moonligh.caseanalysis.domain.caseanalysis.ledger.EvidenceMatrixRow;
import com.moonligh.caseanalysis.domain.caseanalysis.ledger.IssueConclusion;
import com.moonligh.caseanalysis.domain.caseanalysis.ledger.ResearchQuestion;
import com.moonligh.caseanalysis.domain.caseanalysis.model.CaseFact;
import com.moonligh.caseanalysis.service.caseanalysis.quality.p11.P11QualityIssue;
import com.moonligh.caseanalysis.service.p01p02.MaterialFieldCandidate;
import com.moonligh.caseanalysis.service.p01p02.P01MaterialExtractionService;
import java.util.List;

/** Canonical execution output; this type is never deserialized from Gold resources. */
public record GoldCaseActualSnapshot(
        List<P01MaterialExtractionService.Anchor> p01Anchors,
        List<MaterialFieldCandidate> p02Candidates,
        List<CaseFact> facts,
        List<AnalysisProposition> propositions,
        List<AnalysisElement> elements,
        List<AnalysisIssue> issues,
        List<ResearchQuestion> researchQuestions,
        List<AuthorityRef> authorities,
        List<IssueConclusion> issueConclusions,
        List<EvidenceMatrixRow> evidenceGaps,
        List<P11QualityIssue> p11Findings) {

    public GoldCaseActualSnapshot {
        p01Anchors = safe(p01Anchors);
        p02Candidates = safe(p02Candidates);
        facts = safe(facts);
        propositions = safe(propositions);
        elements = safe(elements);
        issues = safe(issues);
        researchQuestions = safe(researchQuestions);
        authorities = safe(authorities);
        issueConclusions = safe(issueConclusions);
        evidenceGaps = safe(evidenceGaps);
        p11Findings = safe(p11Findings);
    }

    public GoldCaseActualSnapshot withoutElements() {
        return new GoldCaseActualSnapshot(
                p01Anchors, p02Candidates, facts, propositions, List.of(), issues,
                researchQuestions, authorities, issueConclusions, evidenceGaps, p11Findings);
    }

    private static <T> List<T> safe(List<T> rows) {
        return rows == null ? List.of() : List.copyOf(rows);
    }
}
