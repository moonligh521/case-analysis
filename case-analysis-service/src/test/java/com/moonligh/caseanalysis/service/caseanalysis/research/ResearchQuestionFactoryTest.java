package com.moonligh.caseanalysis.service.caseanalysis.research;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.moonligh.caseanalysis.domain.caseanalysis.ledger.AnalysisIssue;
import com.moonligh.caseanalysis.domain.caseanalysis.ledger.ResearchQuestion;
import java.util.List;
import org.junit.jupiter.api.Test;

class ResearchQuestionFactoryTest {

    private final ResearchQuestionFactory factory = new ResearchQuestionFactory();

    @Test
    void criticalAndHighIssuesAlwaysProducePrimaryAndCounterQuestions() {
        List<ResearchQuestion> questions = factory.create(List.of(
                issue("i-critical", AnalysisIssue.DecisionImpact.CRITICAL, "shared-element"),
                issue("i-high", AnalysisIssue.DecisionImpact.HIGH, "high-element")),
                "session-1", "3");

        for (String issueId : List.of("i-critical", "i-high")) {
            assertTrue(questions.stream().anyMatch(q ->
                    q.getIssueIds().contains(issueId) && q.getType() == ResearchQuestion.Type.PRIMARY));
            assertTrue(questions.stream().anyMatch(q ->
                    q.getIssueIds().contains(issueId) && q.getType() == ResearchQuestion.Type.COUNTER));
        }
    }

    @Test
    void sharedLegalQuestionIsDeduplicatedAcrossIssues() {
        List<ResearchQuestion> questions = factory.create(List.of(
                issue("i-1", AnalysisIssue.DecisionImpact.CRITICAL, "same-element"),
                issue("i-2", AnalysisIssue.DecisionImpact.HIGH, "same-element")),
                "session-1", "3");

        assertEquals(2, questions.size());
        assertTrue(questions.stream().allMatch(q -> q.getIssueIds().containsAll(List.of("i-1", "i-2"))));
    }

    @Test
    void dedupesByNormalizedLegalSemanticsAndSeparatesPrimaryCounterQueries() {
        AnalysisIssue first = issue("i-1", AnalysisIssue.DecisionImpact.CRITICAL, "physical-e-1");
        first.setTitle("付款条件是否成就？");
        first.setDomain("CONTRACT");
        first.setScenarioCode("SERVICE");
        first.setElementCodes(List.of("OBLIGATION_TRIGGER"));
        AnalysisIssue second = issue("i-2", AnalysisIssue.DecisionImpact.HIGH, "physical-e-2");
        second.setTitle("付款条件 是否成就");
        second.setDomain("CONTRACT");
        second.setScenarioCode("SERVICE");
        second.setElementCodes(List.of("OBLIGATION_TRIGGER"));

        List<ResearchQuestion> questions = factory.create(List.of(first, second), "session-1", "3");

        assertEquals(2, questions.size());
        ResearchQuestion primary = questions.stream()
                .filter(q -> q.getType() == ResearchQuestion.Type.PRIMARY).findFirst().orElseThrow();
        ResearchQuestion counter = questions.stream()
                .filter(q -> q.getType() == ResearchQuestion.Type.COUNTER).findFirst().orElseThrow();
        assertTrue(primary.getIssueIds().containsAll(List.of("i-1", "i-2")));
        assertTrue(counter.getIssueIds().containsAll(List.of("i-1", "i-2")));
        assertTrue(!primary.getQuery().equals(counter.getQuery()));
    }

    @Test
    void highRiskDefensiveAndProceduralIssuesCreateSpecialQuestions() {
        AnalysisIssue defensive = issue("def", AnalysisIssue.DecisionImpact.HIGH, "e-def");
        defensive.setRole(AnalysisIssue.Role.DEFENSIVE);
        AnalysisIssue procedural = issue("proc", AnalysisIssue.DecisionImpact.HIGH, "e-proc");
        procedural.setRole(AnalysisIssue.Role.PROCEDURAL);

        List<ResearchQuestion> questions = factory.create(List.of(defensive, procedural), "s", "1");

        assertTrue(questions.stream().anyMatch(q ->
                q.getIssueIds().contains("def") && q.getType() == ResearchQuestion.Type.EXCEPTION));
        assertTrue(questions.stream().anyMatch(q ->
                q.getIssueIds().contains("proc") && q.getType() == ResearchQuestion.Type.PROCEDURAL));
    }

    private static AnalysisIssue issue(
            String issueId, AnalysisIssue.DecisionImpact impact, String elementId) {
        AnalysisIssue issue = new AnalysisIssue();
        issue.setIssueId(issueId);
        issue.setTitle("问题-" + elementId);
        issue.setDecisionImpact(impact);
        issue.setElementIds(List.of(elementId));
        issue.setStatus(AnalysisIssue.Status.ACTIVE);
        return issue;
    }
}
