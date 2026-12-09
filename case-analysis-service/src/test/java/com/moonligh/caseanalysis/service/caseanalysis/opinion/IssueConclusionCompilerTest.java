package com.moonligh.caseanalysis.service.caseanalysis.opinion;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.moonligh.caseanalysis.domain.caseanalysis.ledger.AnalysisElement;
import com.moonligh.caseanalysis.domain.caseanalysis.ledger.AnalysisIssue;
import com.moonligh.caseanalysis.domain.caseanalysis.ledger.AuthorityRef;
import com.moonligh.caseanalysis.domain.caseanalysis.ledger.IssueConclusion;
import com.moonligh.caseanalysis.domain.caseanalysis.ledger.ResearchQuestion;
import com.moonligh.caseanalysis.domain.caseanalysis.ledger.SupportStatus;
import com.moonligh.caseanalysis.domain.caseanalysis.model.SourceRef;
import com.moonligh.caseanalysis.domain.caseanalysis.model.SourceRefType;
import java.util.List;
import org.junit.jupiter.api.Test;

class IssueConclusionCompilerTest {

    private final IssueConclusionCompiler compiler = new IssueConclusionCompiler();

    @Test
    void criticalResearchGapDowngradesConclusionAndKeepsResolvableIds() {
        AnalysisElement supported = element("e-supported", SupportStatus.SUPPORTED, List.of("fact-1"));
        AnalysisElement unknown = element("e-unknown", SupportStatus.UNKNOWN, List.of());
        AnalysisIssue issue = issue(List.of("e-supported", "e-unknown"));
        ResearchQuestion gap = question(ResearchQuestion.Priority.CRITICAL, ResearchQuestion.CoverageStatus.CRITICAL_GAP);
        AuthorityRef authority = authority("law-1", AuthorityRef.ValidationStatus.VERIFIED);

        IssueConclusion result = compiler.compile(
                issue,
                List.of(supported, unknown),
                List.of(gap),
                List.of(authority),
                new IssueConclusionCompiler.NarrativeDraft(
                        IssueConclusion.ConclusionType.SUPPORTIVE,
                        "现有事实倾向支持，但仍须补足关键研究与证据。",
                        List.of("law-1")),
                "session-1",
                "7");

        assertEquals(IssueConclusion.ConclusionType.CONDITIONAL, result.getConclusionType());
        assertEquals(List.of("e-supported"), result.getSupportingElementIds());
        assertEquals(List.of("e-unknown"), result.getUnknownElementIds());
        assertEquals(List.of("fact-1"), result.getEstablishedFactIds());
        assertFalse(result.getConditions().isEmpty());
        assertTrue(result.getSourceRefs().stream().allMatch(ref -> ref.refId() != null));
    }

    @Test
    void caseBudgetSkipWithVerifiedNormativeAddsConditionWithoutDowngradingType() {
        AnalysisElement supported = element("e-supported", SupportStatus.SUPPORTED, List.of("fact-1"));
        AnalysisIssue issue = issue(List.of("e-supported"));
        ResearchQuestion partial = question(
                ResearchQuestion.Priority.CRITICAL, ResearchQuestion.CoverageStatus.PARTIAL);
        partial.setExpectedAuthorityType(ResearchQuestion.ExpectedAuthorityType.BOTH);
        partial.setCoverageNotes(List.of("案例检索受预算限制未完成"));
        AuthorityRef law = authority("law-1", AuthorityRef.ValidationStatus.VERIFIED);
        law.setRqId("rq-1");
        law.setAuthorityType(AuthorityRef.AuthorityType.NORMATIVE);
        law.setIssueIds(List.of("issue-1"));

        IssueConclusion result = compiler.compile(
                issue, List.of(supported), List.of(partial), List.of(law),
                null, "session-1", "7");

        assertEquals(IssueConclusion.ConclusionType.SUPPORTIVE, result.getConclusionType());
        assertTrue(result.getConditions().contains("案例检索受预算限制未完成"));
        assertFalse(result.getConditions().stream().anyMatch(text -> text.contains("规范依据核验")));
    }

    @Test
    void narrativeCannotInventAuthorityIdsOrContradictStructuredType() {
        AnalysisElement unknown = element("e-unknown", SupportStatus.UNKNOWN, List.of());
        AnalysisIssue issue = issue(List.of("e-unknown"));

        IssueConclusion result = compiler.compile(
                issue,
                List.of(unknown),
                List.of(question(ResearchQuestion.Priority.HIGH, ResearchQuestion.CoverageStatus.NO_AUTHORITY)),
                List.of(authority("law-unresolved", AuthorityRef.ValidationStatus.UNRESOLVED)),
                new IssueConclusionCompiler.NarrativeDraft(
                        IssueConclusion.ConclusionType.SUPPORTIVE,
                        "依据 invented-law 可确定支持。",
                        List.of("invented-law")),
                "session-1",
                "7");

        assertEquals(IssueConclusion.ConclusionType.UNDETERMINED, result.getConclusionType());
        assertTrue(result.getAuthorityRefs().isEmpty());
        assertFalse(result.getConclusion().contains("invented-law"));
    }

    @Test
    void narrativeContributesPartyArgumentsConditionsActionsAndCounterAuthoritiesOnly() {
        AnalysisElement supported = element("e-supported", SupportStatus.SUPPORTED, List.of("fact-1"));
        AnalysisIssue issue = issue(List.of("e-supported"));
        ResearchQuestion primary = question(
                "rq-primary", ResearchQuestion.Type.PRIMARY,
                ResearchQuestion.Priority.CRITICAL, ResearchQuestion.CoverageStatus.COMPLETE);
        ResearchQuestion counter = question(
                "rq-counter", ResearchQuestion.Type.COUNTER,
                ResearchQuestion.Priority.CRITICAL, ResearchQuestion.CoverageStatus.COMPLETE);
        AuthorityRef primaryRef = authority("law-primary", AuthorityRef.ValidationStatus.VERIFIED);
        primaryRef.setRqId("rq-primary");
        primaryRef.setIssueIds(List.of("issue-1"));
        primaryRef.setAuthorityType(AuthorityRef.AuthorityType.NORMATIVE);
        AuthorityRef counterRef = authority("law-counter", AuthorityRef.ValidationStatus.VERIFIED);
        counterRef.setRqId("rq-counter");
        counterRef.setIssueIds(List.of("issue-1"));
        counterRef.setAuthorityType(AuthorityRef.AuthorityType.NORMATIVE);

        IssueConclusion result = compiler.compile(
                issue,
                List.of(supported),
                List.of(primary, counter),
                List.of(primaryRef, counterRef),
                new IssueConclusionCompiler.NarrativeDraft(
                        IssueConclusion.ConclusionType.SUPPORTIVE,
                        "原告论据较强，但被告提出反向解释。",
                        List.of("law-primary", "law-counter"),
                        java.util.Map.of("CLAIMANT", "付款条件已成就", "RESPONDENT", "验收尚未完成"),
                        List.of("以验收材料核实为条件"),
                        List.of("调取验收记录")),
                "session-1",
                "7");

        assertEquals(List.of("law-primary"), result.getAuthorityRefs());
        assertEquals(List.of("law-counter"), result.getCounterAuthorityRefs());
        assertEquals(2, result.getPartyArguments().size());
        assertTrue(result.getConditions().contains("以验收材料核实为条件"));
        assertTrue(result.getNextActions().contains("调取验收记录"));
    }

    @Test
    void illegalAuthorityIsStrippedWithoutDiscardingLegalNarrativeOrArguments() {
        AnalysisElement supported = element("e-supported", SupportStatus.SUPPORTED, List.of("fact-1"));
        ResearchQuestion primary = question(
                "rq-primary", ResearchQuestion.Type.PRIMARY,
                ResearchQuestion.Priority.HIGH, ResearchQuestion.CoverageStatus.COMPLETE);
        AuthorityRef law = authority("law-legal", AuthorityRef.ValidationStatus.VERIFIED);
        law.setRqId("rq-primary");
        law.setIssueIds(List.of("issue-1"));
        law.setAuthorityType(AuthorityRef.AuthorityType.NORMATIVE);

        IssueConclusion result = compiler.compile(
                issue(List.of("e-supported")),
                List.of(supported),
                List.of(primary),
                List.of(law),
                new IssueConclusionCompiler.NarrativeDraft(
                        IssueConclusion.ConclusionType.SUPPORTIVE,
                        "P05认为现有材料支持付款请求，但仍应核对验收记录。",
                        List.of("law-legal", "law-foreign"),
                        java.util.Map.of("CLAIMANT", "已完成付款前提", "RESPONDENT", "验收记录不足"),
                        List.of("以验收真实性为条件"),
                        List.of("核验验收原件")),
                "s",
                "1");

        assertEquals("P05认为现有材料支持付款请求，但仍应核对验收记录。", result.getConclusion());
        assertEquals(List.of("law-legal"), result.getAuthorityRefs());
        assertEquals(2, result.getPartyArguments().size());
        assertTrue(result.getConditions().stream().anyMatch(value -> value.contains("law-foreign")));
    }

    @Test
    void noQuestionOrVerifiedNormativeAuthorityCannotBeSupportive() {
        AnalysisElement supported = element("e-supported", SupportStatus.SUPPORTED, List.of("fact-1"));
        IssueConclusion result = compiler.compile(
                issue(List.of("e-supported")), List.of(supported), List.of(), List.of(), null, "session-1", "7");

        assertEquals(IssueConclusion.ConclusionType.UNDETERMINED, result.getConclusionType());
    }

    @Test
    void authorityMustBindThroughCurrentIssueResearchQuestionTopology() {
        AnalysisElement supported = element("e-supported", SupportStatus.SUPPORTED, List.of("fact-1"));
        ResearchQuestion current = question(
                "rq-current", ResearchQuestion.Type.PRIMARY,
                ResearchQuestion.Priority.HIGH, ResearchQuestion.CoverageStatus.COMPLETE);
        AuthorityRef emptyIssues = authority("law-empty-issues", AuthorityRef.ValidationStatus.VERIFIED);
        emptyIssues.setRqId("rq-current");
        emptyIssues.setIssueIds(List.of());
        emptyIssues.setAuthorityType(AuthorityRef.AuthorityType.NORMATIVE);
        AuthorityRef foreignRq = authority("law-foreign-rq", AuthorityRef.ValidationStatus.VERIFIED);
        foreignRq.setRqId("rq-foreign");
        foreignRq.setIssueIds(List.of("issue-1"));
        foreignRq.setAuthorityType(AuthorityRef.AuthorityType.NORMATIVE);

        IssueConclusion result = compiler.compile(
                issue(List.of("e-supported")), List.of(supported), List.of(current),
                List.of(emptyIssues, foreignRq), null, "session-1", "7");

        assertEquals(IssueConclusion.ConclusionType.CONDITIONAL, result.getConclusionType());
        assertTrue(result.getAuthorityRefs().isEmpty());
        assertTrue(result.getCounterAuthorityRefs().isEmpty());
    }

    @Test
    void evidenceGapUsesElementIdAndEstablishedFactsExcludeContestedSupport() {
        AnalysisElement partial = element("e-partial", SupportStatus.PARTIALLY_SUPPORTED, List.of("fact-partial"));
        AnalysisElement contested = element("e-contested", SupportStatus.CONTESTED, List.of("fact-contested"));
        ResearchQuestion q = question(
                "rq-primary", ResearchQuestion.Type.PRIMARY,
                ResearchQuestion.Priority.HIGH, ResearchQuestion.CoverageStatus.COMPLETE);
        AuthorityRef law = authority("law-1", AuthorityRef.ValidationStatus.VERIFIED);
        law.setRqId("rq-primary");
        law.setIssueIds(List.of("issue-1"));
        law.setAuthorityType(AuthorityRef.AuthorityType.NORMATIVE);

        IssueConclusion result = compiler.compile(
                issue(List.of("e-partial", "e-contested")),
                List.of(partial, contested),
                List.of(q),
                List.of(law),
                null,
                "session-1",
                "7");

        assertEquals(List.of("fact-partial"), result.getEstablishedFactIds());
        assertTrue(result.getEvidenceGapIds().containsAll(List.of("e-partial", "e-contested")));
        assertFalse(result.getEvidenceGapIds().stream().anyMatch(id -> id.endsWith(":gap")));
    }

    @Test
    void conditionalDependencyDowngradesOtherwiseSupportiveConclusion() {
        AnalysisElement supported = element("e-supported", SupportStatus.SUPPORTED, List.of("fact-1"));
        AnalysisIssue issue = issue(List.of("e-supported"));
        issue.setDependsOnIssueIds(List.of("dependency"));
        ResearchQuestion q = question(
                "rq-primary", ResearchQuestion.Type.PRIMARY,
                ResearchQuestion.Priority.HIGH, ResearchQuestion.CoverageStatus.COMPLETE);
        AuthorityRef law = authority("law-1", AuthorityRef.ValidationStatus.VERIFIED);
        law.setRqId("rq-primary");
        law.setIssueIds(List.of("issue-1"));
        law.setAuthorityType(AuthorityRef.AuthorityType.NORMATIVE);

        IssueConclusion result = compiler.compile(
                issue, List.of(supported), List.of(q), List.of(law), null, "s", "1",
                java.util.Map.of("dependency", IssueConclusion.ConclusionType.CONDITIONAL));

        assertEquals(IssueConclusion.ConclusionType.CONDITIONAL, result.getConclusionType());
    }

    private static AnalysisIssue issue(List<String> elementIds) {
        AnalysisIssue issue = new AnalysisIssue();
        issue.setIssueId("issue-1");
        issue.setElementIds(elementIds);
        issue.setDecisionImpact(AnalysisIssue.DecisionImpact.CRITICAL);
        issue.setSourceRefs(List.of(source("issue-source")));
        return issue;
    }

    private static AnalysisElement element(String id, SupportStatus status, List<String> facts) {
        AnalysisElement element = new AnalysisElement();
        element.setElementId(id);
        element.setSupportStatus(status);
        element.setSupportingFactIds(facts);
        element.setSourceRefs(List.of(source("source-" + id)));
        return element;
    }

    private static ResearchQuestion question(
            ResearchQuestion.Priority priority, ResearchQuestion.CoverageStatus coverage) {
        return question("rq-1", ResearchQuestion.Type.PRIMARY, priority, coverage);
    }

    private static ResearchQuestion question(
            String rqId,
            ResearchQuestion.Type type,
            ResearchQuestion.Priority priority,
            ResearchQuestion.CoverageStatus coverage) {
        ResearchQuestion question = new ResearchQuestion();
        question.setRqId(rqId);
        question.setIssueIds(List.of("issue-1"));
        question.setType(type);
        question.setPriority(priority);
        question.setCoverageStatus(coverage);
        question.setSourceRefs(List.of(source("rq-source")));
        return question;
    }

    private static AuthorityRef authority(String id, AuthorityRef.ValidationStatus status) {
        AuthorityRef ref = new AuthorityRef();
        ref.setRetrievalHitId(id);
        ref.setValidationStatus(status);
        ref.setSourceRefs(List.of(source(id)));
        return ref;
    }

    private static SourceRef source(String id) {
        return new SourceRef(null, null, null, null, null, id, null, SourceRefType.RULE, id);
    }
}
