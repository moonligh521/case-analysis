package com.moonligh.caseanalysis.service.caseanalysis.quality.p11;

import static org.junit.jupiter.api.Assertions.assertEquals;

import com.moonligh.caseanalysis.domain.caseanalysis.ledger.ResearchQuestion;
import java.util.List;
import org.junit.jupiter.api.Test;

class CounterfactualValidatorTest {
    private final CounterfactualValidator validator = new CounterfactualValidator();

    @Test
    void soleDecisiveFactRequiresDowngradeOrBlock() {
        var doc = P11TestFixtures.clean("CONTRACT");
        doc.getIssueConclusions().get(0).setEstablishedFactIds(List.of("fact-1"));
        doc.getOrganize().getCaseFacts().add(P11TestFixtures.caseFact("fact-1", "CASE_FACT", "唯一事实"));
        var supporting = P11ValidationSupport.element(P11ValidationContext.from(doc),
                doc.getIssueConclusions().get(0).getSupportingElementIds().get(0));
        supporting.setSupportingFactIds(List.of("fact-1"));
        supporting.setPropositionIds(List.of());
        assertIssue(doc, "COUNTERFACTUAL_SOLE_FACT_NOT_DOWNGRADED", List.of("issue-1", "fact-1"), "STEP2/P03");
    }

    @Test
    void soleAuthorityRequiresDowngradeOrBlock() {
        var doc = P11TestFixtures.clean("CONTRACT");
        String authorityId = doc.getAuthorityRefs().get(0).getRetrievalHitId();
        doc.getIssueConclusions().get(0).setAuthorityRefs(List.of(authorityId));
        assertIssue(doc, "COUNTERFACTUAL_SOLE_AUTHORITY_NOT_DOWNGRADED",
                List.of("issue-1", authorityId), "STEP3/P04");
    }

    @Test
    void criticalResearchGapBlocksCertainConclusion() {
        var doc = P11TestFixtures.clean("CONTRACT");
        var rq = doc.getResearchQuestions().stream()
                .filter(q -> q.getIssueIds().contains("issue-1")).findFirst().orElseThrow();
        rq.setPriority(ResearchQuestion.Priority.CRITICAL);
        rq.setCoverageStatus(ResearchQuestion.CoverageStatus.CRITICAL_GAP);
        assertIssue(doc, "CRITICAL_GAP_CERTAINTY",
                List.of(rq.getRqId(), "issue-1"), "STEP3/P04");
    }

    @Test
    void resultBoundToAnotherIssueRevisionBlocks() {
        var doc = P11TestFixtures.clean("CONTRACT");
        doc.getResults().getJudgment().setIssueRevision("6");
        assertIssue(doc, "RESULT_ISSUE_REVISION_MISMATCH", List.of("judgment", "6", "7"), "STEP4/P06-P10");
    }

    @Test
    void projectionContradictingP05Blocks() {
        var doc = P11TestFixtures.clean("CONTRACT");
        doc.getResults().getOpinion().getSections().get(0).put("conclusionType", "ADVERSE");
        assertIssue(doc, "RESULT_CONCLUSION_CONTRADICTION", List.of("opinion", "issue-1"), "STEP4/P06-P10");
    }

    @Test
    void certainConclusionWithNoCanonicalSupportBlocksDirectly() {
        var doc = P11TestFixtures.clean("CONTRACT");
        doc.getIssueConclusions().get(0).setEstablishedFactIds(List.of());
        doc.getIssueConclusions().get(0).setSupportingElementIds(List.of());

        assertIssue(doc, "COUNTERFACTUAL_CERTAIN_WITHOUT_SUPPORT", List.of("issue-1"), "STEP3/P04/P05");
    }

    @Test
    void certainConclusionWithNoVerifiedAuthorityBlocksDirectly() {
        var doc = P11TestFixtures.clean("CONTRACT");
        doc.getIssueConclusions().get(0).setAuthorityRefs(List.of());
        doc.getIssueConclusions().get(0).setCounterAuthorityRefs(List.of());

        assertIssue(doc, "COUNTERFACTUAL_CERTAIN_WITHOUT_AUTHORITY", List.of("issue-1"), "STEP3/P04");
    }

    private void assertIssue(
            com.moonligh.caseanalysis.infra.caseanalysis.CaseAnalysisSessionDocument doc,
            String code,
            List<String> relatedIds,
            String repairStep) {
        P11QualityIssue issue = validator.validate(P11ValidationContext.from(doc)).stream()
                .filter(i -> code.equals(i.code())).findFirst().orElseThrow();
        assertEquals(P11IssueSeverity.BLOCKER, issue.severity());
        assertEquals(relatedIds, issue.relatedIds());
        assertEquals(repairStep, issue.repairStep());
    }
}
