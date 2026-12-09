package com.moonligh.caseanalysis.service.caseanalysis.quality.p11;

import com.moonligh.caseanalysis.domain.caseanalysis.ledger.AnalysisElement;
import com.moonligh.caseanalysis.domain.caseanalysis.ledger.AnalysisIssue;
import com.moonligh.caseanalysis.domain.caseanalysis.ledger.AuthorityRef;
import com.moonligh.caseanalysis.domain.caseanalysis.ledger.IssueConclusion;
import com.moonligh.caseanalysis.domain.caseanalysis.ledger.ResearchQuestion;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** Recomputes whether a certain P05 conclusion retains canonical support after removals. */
public final class CounterfactualEvaluator {
    public List<P11QualityIssue> evaluate(P11ValidationContext context) {
        List<P11QualityIssue> out = new ArrayList<>();
        Set<String> verified = context.allAuthorityRefs().stream()
                .filter(a -> a != null && a.getValidationStatus() == AuthorityRef.ValidationStatus.VERIFIED)
                .map(AuthorityRef::getRetrievalHitId)
                .collect(java.util.stream.Collectors.toSet());
        Map<String, AnalysisIssue> issues = context.issues().stream()
                .filter(java.util.Objects::nonNull)
                .collect(java.util.stream.Collectors.toMap(
                        AnalysisIssue::getIssueId, i -> i, (left, right) -> left));
        for (IssueConclusion conclusion : context.issueConclusions()) {
            if (!P11ValidationSupport.certain(conclusion)) continue;
            Set<String> facts = supportingFacts(context, conclusion);
            List<String> authoritySide = P11ValidationSupport.safe(conclusion.getAuthorityRefs());
            List<String> usableAuthorities = authoritySide.stream().filter(verified::contains).distinct().toList();
            if (facts.isEmpty() && conclusion.getConclusionType() == IssueConclusion.ConclusionType.SUPPORTIVE) {
                out.add(block("COUNTERFACTUAL_CERTAIN_WITHOUT_SUPPORT", List.of(conclusion.getIssueId()),
                        "确定结论没有 canonical Fact 支持"));
            } else if (facts.size() == 1) {
                out.add(P11ValidationSupport.blocker(
                        "COUNTERFACTUAL_SOLE_FACT_NOT_DOWNGRADED",
                        List.of(conclusion.getIssueId(), facts.iterator().next()),
                        "移除唯一支持 Fact 后结论应降级", P11ValidationSupport.FACT_REPAIR));
                cascadeDependents(out, issues, conclusion.getIssueId(), context);
            }
            if (usableAuthorities.isEmpty()) {
                out.add(authorityBlock("COUNTERFACTUAL_CERTAIN_WITHOUT_AUTHORITY",
                        List.of(conclusion.getIssueId()), "确定结论没有 VERIFIED Authority"));
            } else if (usableAuthorities.size() == 1) {
                out.add(authorityBlock("COUNTERFACTUAL_SOLE_AUTHORITY_NOT_DOWNGRADED",
                        List.of(conclusion.getIssueId(), usableAuthorities.get(0)),
                        "唯一法源转为 UNRESOLVED 后结论应降级"));
            }
            for (ResearchQuestion rq : context.researchQuestions()) {
                if (rq != null && rq.getPriority() == ResearchQuestion.Priority.CRITICAL
                        && P11ValidationSupport.safe(rq.getIssueIds()).contains(conclusion.getIssueId())
                        && (rq.getCoverageStatus() == ResearchQuestion.CoverageStatus.CRITICAL_GAP
                                || rq.getCoverageStatus() == ResearchQuestion.CoverageStatus.NO_AUTHORITY)) {
                    out.add(authorityBlock("CRITICAL_GAP_CERTAINTY",
                            List.of(rq.getRqId(), conclusion.getIssueId()),
                            "关键研究问题缺口禁止确定结论"));
                }
            }
        }
        return out.stream().distinct().toList();
    }

    private static Set<String> supportingFacts(
            P11ValidationContext context, IssueConclusion conclusion) {
        Set<String> facts = new LinkedHashSet<>(P11ValidationSupport.safe(conclusion.getEstablishedFactIds()));
        List<String> elementIds = conclusion.getConclusionType() == IssueConclusion.ConclusionType.ADVERSE
                ? P11ValidationSupport.safe(conclusion.getAdverseElementIds())
                : P11ValidationSupport.safe(conclusion.getSupportingElementIds());
        for (String elementId : elementIds) {
            AnalysisElement element = P11ValidationSupport.element(context, elementId);
            if (element == null) continue;
            facts.addAll(conclusion.getConclusionType() == IssueConclusion.ConclusionType.ADVERSE
                    ? P11ValidationSupport.safe(element.getAdverseFactIds())
                    : P11ValidationSupport.safe(element.getSupportingFactIds()));
            for (String propositionId : P11ValidationSupport.safe(element.getPropositionIds())) {
                context.propositions().stream()
                        .filter(p -> p != null && propositionId.equals(p.getPropositionId()))
                        .findFirst().ifPresent(p -> facts.addAll(
                                conclusion.getConclusionType() == IssueConclusion.ConclusionType.ADVERSE
                                        ? P11ValidationSupport.safe(p.getAdverseFactIds())
                                        : P11ValidationSupport.safe(p.getSupportingFactIds())));
            }
        }
        facts.removeIf(id -> context.canonicalFacts().stream()
                .noneMatch(f -> f != null && id.equals(f.getCaseFactId())));
        return facts;
    }

    private static void cascadeDependents(
            List<P11QualityIssue> out,
            Map<String, AnalysisIssue> issues,
            String removedIssue,
            P11ValidationContext context) {
        for (AnalysisIssue issue : issues.values()) {
            if (!P11ValidationSupport.safe(issue.getDependsOnIssueIds()).contains(removedIssue)) continue;
            boolean certain = context.issueConclusions().stream()
                    .anyMatch(c -> c != null && issue.getIssueId().equals(c.getIssueId())
                            && P11ValidationSupport.certain(c));
            if (certain) {
                out.add(block("COUNTERFACTUAL_DEPENDENCY_NOT_DOWNGRADED",
                        List.of(removedIssue, issue.getIssueId()),
                        "基础争点失去唯一支持后依赖争点必须降级"));
            }
        }
    }

    private static P11QualityIssue block(String code, List<String> ids, String message) {
        return P11ValidationSupport.blocker(code, ids, message, P11ValidationSupport.ISSUE_REPAIR);
    }

    private static P11QualityIssue authorityBlock(String code, List<String> ids, String message) {
        return P11ValidationSupport.blocker(code, ids, message, P11ValidationSupport.AUTHORITY_REPAIR);
    }
}
