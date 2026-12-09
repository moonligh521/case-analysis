package com.moonligh.caseanalysis.service.caseanalysis.goldset;

import com.moonligh.caseanalysis.domain.caseanalysis.ledger.AnalysisElement;
import com.moonligh.caseanalysis.domain.caseanalysis.ledger.AnalysisIssue;
import com.moonligh.caseanalysis.domain.caseanalysis.ledger.AnalysisProposition;
import com.moonligh.caseanalysis.domain.caseanalysis.ledger.AuthorityRef;
import com.moonligh.caseanalysis.domain.caseanalysis.ledger.IssueConclusion;
import com.moonligh.caseanalysis.domain.caseanalysis.ledger.ResearchQuestion;
import com.moonligh.caseanalysis.domain.caseanalysis.ledger.SupportStatus;
import com.moonligh.caseanalysis.domain.caseanalysis.model.CaseFact;
import com.moonligh.caseanalysis.service.p01p02.P01P02GoldSet;
import com.moonligh.caseanalysis.service.p01p02.P01P02GoldSetEvaluator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Predicate;

/** Bounded evaluator of production-derived snapshots. */
public final class GoldSetRunner {
    private final GoldThresholdPolicy thresholds;
    private final GoldCaseExecutionPort execution;

    public GoldSetRunner(GoldThresholdPolicy thresholds) {
        this(thresholds, new DeterministicGoldCaseExecutionAdapter());
    }

    public GoldSetRunner(GoldThresholdPolicy thresholds, GoldCaseExecutionPort execution) {
        this.thresholds = java.util.Objects.requireNonNull(thresholds, "thresholds");
        this.execution = java.util.Objects.requireNonNull(execution, "execution");
    }

    public GoldSetReport run(GoldSetRegistry registry) {
        int[] totals = new int[27];
        int warningCount = 0;
        try {
            for (CaseAnalysisGoldCase goldCase : registry.cases()) {
                GoldCaseActualSnapshot actual = execution.execute(goldCase.executionInput());
                if (actual == null) throw new IllegalStateException("Gold execution returned null");
                add(totals, evaluate(goldCase, actual));
                warningCount += (int) actual.p11Findings().stream()
                        .filter(row -> row.severity()
                                == com.moonligh.caseanalysis.service.caseanalysis.quality.p11.P11IssueSeverity.WARNING)
                        .count();
            }
            boolean denominators = true;
            for (int index : new int[] {3, 5, 7, 9, 12, 14, 16, 18, 20, 23, 25}) {
                denominators &= totals[index] > 0;
            }
            List<String> notEvaluated = totals[1] == 0
                    ? List.of("P01_OCR_PAGE_QUALITY")
                    : List.of();
            GoldMetrics metrics = new GoldMetrics(
                    ratio(totals[0], totals[1]), ratio(totals[2], totals[3]),
                    ratio(totals[4], totals[5]), ratio(totals[6], totals[7]),
                    ratio(totals[8], totals[9]), totals[10],
                    ratio(totals[11], totals[12]), ratio(totals[13], totals[14]),
                    ratio(totals[15], totals[16]), ratio(totals[17], totals[18]),
                    ratio(totals[19], totals[20]), totals[21],
                    ratio(totals[22], totals[23]), ratio(totals[24], totals[25]), totals[26], warningCount,
                    denominators, notEvaluated);
            return thresholds.evaluate(metrics, registry.cases().size());
        } catch (RuntimeException error) {
            return GoldSetReport.evaluatorError(registry.cases().size(), error);
        }
    }

    private static GoldCaseEvaluation evaluate(CaseAnalysisGoldCase gold, GoldCaseActualSnapshot actual) {
        CaseAnalysisGoldCase.Expected expected = gold.expected();

        List<P01P02GoldSet.Field> p02Expected = expected.p02Fields().stream()
                .map(field -> new P01P02GoldSet.Field(
                        field.fieldType(), field.normalizedValue(), field.pageNo(), field.fileName(),
                        field.mustLocate(), field.presentInMaterial()))
                .toList();
        int p02 = P01P02GoldSetEvaluator.matchedCount(p02Expected, actual.p02Candidates());
        int facts = count(expected.facts(), fact -> actual.facts().stream().anyMatch(row ->
                fact.id().equals(row.getCaseFactId())
                        && fact.id().equals(row.getFactId())
                        && fact.sessionId().equals(row.getSessionId())
                        && fact.subject().equals(row.getSubject())
                        && fact.predicate().equals(row.getPredicate())
                        && fact.object().equals(row.getObject())
                        && normalized(fact.time()).equals(normalized(row.getTime()))
                        && sameAmount(fact.amount(), row.getAmount())
                        && normalized(fact.unit()).equals(normalized(row.getUnit()))
                        && fact.status().equals(row.getStatus())
                        && fact.revision().equals(row.getRevision())
                        && row.getCreatedAt() != null
                        && fact.state().equals(String.valueOf(row.getInformationState()))
                        && exactFactAnchors(gold, fact, row)));
        int propositions = count(expected.propositions(), proposition -> actual.propositions().stream().anyMatch(row ->
                proposition.id().equals(row.getPropositionId())
                        && proposition.state().equals(String.valueOf(row.getStatus()))
                        && same(proposition.supportingFactIds(), row.getSupportingFactIds())
                        && same(proposition.adverseFactIds(), row.getAdverseFactIds())
                        && same(proposition.evidenceIds(), row.getEvidenceIds())));
        int elements = count(expected.elements(), element -> actual.elements().stream().anyMatch(row ->
                element.id().equals(row.getElementId())
                        && element.code().equals(row.getElementCode())
                        && element.state().equals(String.valueOf(row.getSupportStatus()))
                        && same(element.propositionIds(), row.getPropositionIds())
                        && same(element.supportingFactIds(), row.getSupportingFactIds())
                        && same(element.adverseFactIds(), row.getAdverseFactIds())
                        && same(element.contestedFactIds(), row.getContestedFactIds())
                        && same(element.evidenceIds(), row.getEvidenceIds())));
        int issues = count(expected.issues(), issue -> actual.issues().stream().anyMatch(row ->
                issue.id().equals(row.getIssueId())
                        && issue.status().equals(String.valueOf(row.getStatus()))
                        && same(issue.elementIds(), row.getElementIds())
                        && same(issue.elementCodes(), row.getElementCodes())));
        Set<String> activatedCodes = actual.issues().stream()
                .filter(issue -> issue.getStatus() != AnalysisIssue.Status.INACTIVE
                        && issue.getStatus() != AnalysisIssue.Status.STALE)
                .flatMap(issue -> issue.getElementCodes().stream())
                .collect(java.util.stream.Collectors.toSet());
        int falseIssues = (int) expected.forbiddenIssueElementCodes().stream()
                .filter(activatedCodes::contains).distinct().count();
        int rqs = count(expected.researchQuestions(), rq -> actual.researchQuestions().stream().anyMatch(row ->
                rq.id().equals(row.getRqId())
                        && rq.type().equals(String.valueOf(row.getType()))
                        && rq.coverageStatus().equals(String.valueOf(row.getCoverageStatus()))
                        && same(rq.issueIds(), row.getIssueIds())));
        int authorities = count(expected.authorities(), authority -> actual.authorities().stream().anyMatch(row ->
                authorityRetrievalId(authority).equals(row.getRetrievalHitId())
                        && authority.type().equals(String.valueOf(row.getAuthorityType()))
                        && authority.status().equals(String.valueOf(row.getValidationStatus()))
                        && authority.textAnchor().equals(row.getTextAnchor())
                        && authority.rqIds().equals(List.of(row.getRqId()))
                        && same(authority.issueIds(), row.getIssueIds())));
        int conclusions = count(expected.issueConclusions(), conclusion -> actual.issueConclusions().stream()
                .anyMatch(row -> conclusion.id().equals(row.getConclusionId())
                        && conclusion.type().equals(String.valueOf(row.getConclusionType()))
                        && conclusion.issueId().equals(row.getIssueId())
                        && same(conclusion.supportingElementIds(), row.getSupportingElementIds())
                        && same(conclusion.adverseElementIds(), row.getAdverseElementIds())
                        && same(conclusion.evidenceGapIds(), row.getEvidenceGapIds())
                        && same(conclusion.authorityRefs(), row.getAuthorityRefs())
                        && same(conclusion.counterAuthorityRefs(), row.getCounterAuthorityRefs())
                        && same(conclusion.conditions(), row.getConditions())));
        int gaps = count(expected.evidenceGaps(), gap -> actual.evidenceGaps().stream().anyMatch(row ->
                gap.id().equals(row.getRowId())
                        && gap.propositionId().equals(row.getPropositionId())
                        && same(gap.elementIds(), row.getElementIds())
                        && java.util.Objects.equals(gap.gap(), row.getGap())
                        && java.util.Objects.equals(gap.action(), row.getAction())
                        && java.util.Objects.equals(gap.priority(), row.getPriority())));
        int blockers = count(expected.p11Blockers(), code -> actual.p11Findings().stream()
                .anyMatch(row -> code.equals(row.code())
                        && row.severity()
                            == com.moonligh.caseanalysis.service.caseanalysis.quality.p11.P11IssueSeverity.BLOCKER));
        Set<String> expectedBlockerCodes = new HashSet<>(expected.p11Blockers());
        int unexpectedBlockers = (int) actual.p11Findings().stream()
                .filter(row -> row.severity()
                        == com.moonligh.caseanalysis.service.caseanalysis.quality.p11.P11IssueSeverity.BLOCKER)
                .map(com.moonligh.caseanalysis.service.caseanalysis.quality.p11.P11QualityIssue::code)
                .filter(code -> !expectedBlockerCodes.contains(code))
                .distinct()
                .count();

        return new GoldCaseEvaluation(
                "NOT_EVALUATED".equals(expected.p01Status())
                        ? 0 : p01Matches(expected.sourceAnchors(), actual.p01Anchors()),
                "NOT_EVALUATED".equals(expected.p01Status()) ? 0 : expected.sourceAnchors().size(),
                p02, expected.p02Fields().size(),
                facts, expected.facts().size(),
                propositions, expected.propositions().size(),
                elements, expected.elements().size(),
                partyPollution(gold, actual.facts()),
                issues, expected.issues().size(),
                falseIssues, expected.forbiddenIssueElementCodes().size(),
                rqs, expected.researchQuestions().size(),
                authorities, expected.authorities().size(),
                conclusions, expected.issueConclusions().size(),
                unsupportedCertain(actual),
                gaps, expected.evidenceGaps().size(),
                blockers, expected.p11Blockers().size(), unexpectedBlockers);
    }

    private static int partyPollution(CaseAnalysisGoldCase gold, List<CaseFact> facts) {
        String source = gold.input().confirmedOcr().stream().flatMap(material -> material.pages().stream())
                .map(CaseAnalysisGoldCase.Page::text).collect(java.util.stream.Collectors.joining("\n"));
        return (int) facts.stream()
                .filter(fact -> "RESPONSIBLE_PARTY".equals(fact.getSemanticType())
                        || "CONTRACT_RELATION".equals(fact.getSemanticType()))
                .filter(fact -> fact.getSourceRefs().isEmpty()
                        || fact.getSourceRefs().stream().noneMatch(ref ->
                                ref.quote() != null && source.contains(ref.quote())))
                .count();
    }

    private static boolean exactFactAnchors(
            CaseAnalysisGoldCase gold, CaseAnalysisGoldCase.ExpectedFact expected, CaseFact actual) {
        Map<String, CaseAnalysisGoldCase.ExpectedAnchor> anchors = gold.expected().sourceAnchors().stream()
                .collect(java.util.stream.Collectors.toMap(
                        CaseAnalysisGoldCase.ExpectedAnchor::anchorId, row -> row));
        if (!same(expected.anchorIds(), actual.getSourceRefs().stream().map(ref -> ref.refId()).toList())) {
            return false;
        }
        return expected.anchorIds().stream().allMatch(anchorId -> actual.getSourceRefs().stream().anyMatch(ref -> {
            CaseAnalysisGoldCase.ExpectedAnchor anchor = anchors.get(anchorId);
            if (anchor == null) return false;
            return anchorId.equals(ref.refId())
                    && anchorId.equals(ref.factId())
                    && anchor.fileName().equals(ref.fileName())
                    && Integer.valueOf(anchor.pageNo()).equals(ref.pageFrom())
                    && Integer.valueOf(anchor.pageNo()).equals(ref.pageTo())
                    && java.util.Objects.equals(anchor.quote(), ref.quote());
        }));
    }

    private static String authorityRetrievalId(CaseAnalysisGoldCase.ExpectedAuthority authority) {
        return authorityRetrievalId(authority.id());
    }

    private static String authorityRetrievalId(String authorityId) {
        int separator = authorityId.indexOf(":RQ-");
        return separator < 0 ? authorityId : authorityId.substring(0, separator);
    }

    private static boolean same(List<String> expected, List<String> actual) {
        return expected != null && actual != null
                && expected.size() == actual.size()
                && new LinkedHashSet<>(expected).equals(new LinkedHashSet<>(actual));
    }

    private static String normalized(String value) {
        return value == null ? "" : value.trim();
    }

    private static boolean sameAmount(java.math.BigDecimal expected, java.math.BigDecimal actual) {
        return expected == null ? actual == null : actual != null && expected.compareTo(actual) == 0;
    }

    private static int unsupportedCertain(GoldCaseActualSnapshot actual) {
        Map<String, AnalysisElement> elements = actual.elements().stream().collect(
                java.util.stream.Collectors.toMap(AnalysisElement::getElementId, row -> row, (a, b) -> a));
        return (int) actual.issueConclusions().stream()
                .filter(conclusion -> conclusion.getConclusionType() == IssueConclusion.ConclusionType.SUPPORTIVE
                        || conclusion.getConclusionType() == IssueConclusion.ConclusionType.ADVERSE)
                .filter(conclusion -> !validOwnAuthorities(conclusion, actual.authorities())
                        || !hasSupportedBasis(conclusion, elements))
                .count();
    }

    private static boolean validOwnAuthorities(
            IssueConclusion conclusion, List<AuthorityRef> authorities) {
        if (conclusion.getAuthorityRefs() == null || conclusion.getAuthorityRefs().isEmpty()) return false;
        return java.util.stream.Stream.concat(
                        conclusion.getAuthorityRefs().stream(),
                        conclusion.getCounterAuthorityRefs().stream())
                .allMatch(id -> authorities.stream().anyMatch(authority ->
                        id.equals(authority.getRetrievalHitId())
                                && authority.getValidationStatus() == AuthorityRef.ValidationStatus.VERIFIED
                                && java.util.Objects.equals(conclusion.getRevision(), authority.getRevision())
                                && authority.getIssueIds() != null
                                && authority.getIssueIds().contains(conclusion.getIssueId())));
    }

    private static int p01Matches(
            List<CaseAnalysisGoldCase.ExpectedAnchor> expected,
            List<com.moonligh.caseanalysis.service.p01p02.P01MaterialExtractionService.Anchor> actual) {
        return count(expected, anchor -> actual.stream().anyMatch(row ->
                anchor.anchorId().equals(row.anchorId())
                        && anchor.materialId().equals(row.materialId())
                        && anchor.fileName().equals(row.fileName())
                        && anchor.pageNo() == row.pageNo()
                        && anchor.quote().equals(row.quote())));
    }

    private static boolean hasSupportedBasis(
            IssueConclusion conclusion, Map<String, AnalysisElement> elements) {
        if (conclusion.getConclusionType() == IssueConclusion.ConclusionType.SUPPORTIVE) {
            return !conclusion.getSupportingElementIds().isEmpty()
                    && conclusion.getSupportingElementIds().stream()
                            .map(elements::get)
                            .allMatch(element -> element != null
                                    && element.getSupportStatus() == SupportStatus.SUPPORTED);
        }
        return !conclusion.getAdverseElementIds().isEmpty()
                && conclusion.getAdverseElementIds().stream()
                        .map(elements::get)
                        .allMatch(element -> element != null
                                && element.getSupportStatus() != SupportStatus.SUPPORTED);
    }

    private static <T> int count(List<T> expected, Predicate<T> predicate) {
        return (int) expected.stream().filter(predicate).count();
    }

    private static int intersection(List<String> expected, List<String> actual) {
        Set<String> got = new HashSet<>(actual);
        return (int) expected.stream().filter(got::contains).distinct().count();
    }

    private static double ratio(int numerator, int denominator) {
        return denominator == 0 ? Double.NaN : (double) numerator / denominator;
    }

    private static void add(int[] t, GoldCaseEvaluation e) {
        int[] values = {
            e.p01Matched(), e.p01Expected(), e.p02Matched(), e.p02Expected(),
            e.factsMatched(), e.factsExpected(), e.propositionsMatched(), e.propositionsExpected(),
            e.elementsMatched(), e.elementsExpected(), e.partyPollutionCount(),
            e.requiredIssuesMatched(), e.requiredIssuesExpected(),
            e.forbiddenIssuesActivated(), e.forbiddenIssuesExpected(),
            e.researchQuestionsMatched(), e.researchQuestionsExpected(),
            e.authoritiesMatched(), e.authoritiesExpected(),
            e.conclusionsMatched(), e.conclusionsExpected(),
            e.unsupportedCertainConclusionCount(),
            e.evidenceGapsMatched(), e.evidenceGapsExpected(),
            e.blockersMatched(), e.blockersExpected(), e.unexpectedBlockerCount()
        };
        for (int i = 0; i < values.length; i++) t[i] += values[i];
    }
}
