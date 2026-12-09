package com.moonligh.caseanalysis.service.caseanalysis.quality.p11;

import com.moonligh.caseanalysis.domain.caseanalysis.ledger.AnalysisElement;
import com.moonligh.caseanalysis.domain.caseanalysis.ledger.AnalysisIssue;
import com.moonligh.caseanalysis.domain.caseanalysis.ledger.IssueConclusion;
import com.moonligh.caseanalysis.domain.caseanalysis.ledger.SupportStatus;
import com.moonligh.caseanalysis.domain.caseanalysis.model.CaseAnalysisResults;
import com.moonligh.caseanalysis.domain.caseanalysis.model.FactItem;
import com.moonligh.caseanalysis.domain.caseanalysis.model.SourceRef;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.springframework.util.StringUtils;

final class P11ValidationSupport {
    static final String MATERIAL_REPAIR = "STEP1/P02";
    static final String FACT_REPAIR = "STEP2/P03";
    static final String AUTHORITY_REPAIR = "STEP3/P04";
    static final String ISSUE_REPAIR = "STEP3/P04/P05";
    static final String RESULT_REPAIR = "STEP4/P06-P10";

    private P11ValidationSupport() {}

    static P11QualityIssue blocker(
            String code, List<String> relatedIds, String message, String repairStep) {
        return new P11QualityIssue(code, P11IssueSeverity.BLOCKER, relatedIds, message, repairStep);
    }

    static <T> List<T> safe(List<T> value) {
        return value == null ? List.of() : value;
    }

    static boolean certain(IssueConclusion conclusion) {
        return conclusion != null
                && (conclusion.getConclusionType() == IssueConclusion.ConclusionType.SUPPORTIVE
                        || conclusion.getConclusionType() == IssueConclusion.ConclusionType.ADVERSE);
    }

    static boolean unsupported(AnalysisElement element) {
        return element == null
                || element.getSupportStatus() == SupportStatus.UNSUPPORTED
                || element.getSupportStatus() == SupportStatus.UNKNOWN;
    }

    static AnalysisElement element(P11ValidationContext context, String id) {
        return context.elements().stream()
                .filter(e -> e != null && id.equals(e.getElementId()))
                .findFirst().orElse(null);
    }

    static FactItem fact(P11ValidationContext context, String id) {
        return context.facts().stream()
                .filter(f -> f != null && id.equals(f.getFactId()))
                .findFirst().orElse(null);
    }

    static AnalysisIssue issue(P11ValidationContext context, String id) {
        return context.issues().stream()
                .filter(i -> i != null && id.equals(i.getIssueId()))
                .findFirst().orElse(null);
    }

    static boolean code(AnalysisElement element, CanonicalElementCode value) {
        return element != null && value != null && value.code().equalsIgnoreCase(element.getElementCode());
    }

    static boolean predicate(FactItem fact, String value) {
        if (fact == null) return false;
        return value.equalsIgnoreCase(fact.getPredicate())
                || value.equalsIgnoreCase(fact.getNormalizedKey());
    }

    static List<ResultBlock> resultBlocks(CaseAnalysisResults results) {
        if (results == null) return List.of();
        List<ResultBlock> blocks = new ArrayList<>();
        if (results.getJudgment() != null) {
            var b = results.getJudgment();
            blocks.add(new ResultBlock("judgment", b.getIssueRevision(), b.getCanonicalIds(),
                    b.getSourceIds(), b.getSourceRefs(), b.getConclusionScopes()));
        }
        if (results.getLawApply() != null) {
            var b = results.getLawApply();
            blocks.add(new ResultBlock("lawApply", b.getIssueRevision(), b.getCanonicalIds(),
                    b.getSourceIds(), b.getSourceRefs(), concat(b.getStatutes(), b.getCases())));
        }
        if (results.getOpinion() != null) {
            var b = results.getOpinion();
            blocks.add(new ResultBlock("opinion", b.getIssueRevision(), b.getCanonicalIds(),
                    b.getSourceIds(), b.getSourceRefs(), b.getSections()));
        }
        if (results.getEvidence() != null) {
            var b = results.getEvidence();
            blocks.add(new ResultBlock("evidence", b.getIssueRevision(), b.getCanonicalIds(),
                    b.getSourceIds(), b.getSourceRefs(), concat(b.getExisting(), b.getToCollect())));
        }
        if (results.getExtend() != null) {
            var b = results.getExtend();
            blocks.add(new ResultBlock("extend", b.getIssueRevision(), b.getCanonicalIds(),
                    b.getSourceIds(), b.getSourceRefs(), b.getItems()));
        }
        return blocks;
    }

    static Set<String> canonicalIds(P11ValidationContext context) {
        Set<String> ids = new LinkedHashSet<>();
        context.facts().forEach(v -> add(ids, v == null ? null : v.getFactId()));
        context.canonicalFacts().forEach(v -> add(ids, v == null ? null : v.getCaseFactId()));
        context.propositions().forEach(v -> add(ids, v == null ? null : v.getPropositionId()));
        context.elements().forEach(v -> add(ids, v == null ? null : v.getElementId()));
        context.issues().forEach(v -> add(ids, v == null ? null : v.getIssueId()));
        context.researchQuestions().forEach(v -> add(ids, v == null ? null : v.getRqId()));
        context.allAuthorityRefs().forEach(v -> add(ids, v == null ? null : v.getRetrievalHitId()));
        context.evidence().forEach(v -> add(ids, v == null ? null : v.getEvidenceId()));
        context.evidenceMatrix().forEach(v -> add(ids, v == null ? null : v.getRowId()));
        return ids;
    }

    static void add(Set<String> values, String value) {
        if (StringUtils.hasText(value)) values.add(value);
    }

    static List<Map<String, Object>> concat(List<Map<String, Object>> left, List<Map<String, Object>> right) {
        List<Map<String, Object>> out = new ArrayList<>();
        out.addAll(safe(left));
        out.addAll(safe(right));
        return out;
    }

    record ResultBlock(
            String name,
            String issueRevision,
            List<String> canonicalIds,
            List<String> sourceIds,
            List<SourceRef> sourceRefs,
            List<Map<String, Object>> statements) {
        ResultBlock {
            canonicalIds = safe(canonicalIds);
            sourceIds = safe(sourceIds);
            sourceRefs = safe(sourceRefs);
            statements = safe(statements);
        }
    }
}
