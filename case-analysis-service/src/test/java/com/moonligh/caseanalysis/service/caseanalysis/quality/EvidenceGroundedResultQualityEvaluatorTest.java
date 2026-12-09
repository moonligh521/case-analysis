package com.moonligh.caseanalysis.service.caseanalysis.quality;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.moonligh.caseanalysis.domain.caseanalysis.model.NodeQualityContext;
import org.junit.jupiter.api.Test;

class EvidenceGroundedResultQualityEvaluatorTest {

    @Test
    void structuralShellCannotPassP08() {
        var report = new P08QualityEvaluator().evaluate(NodeQualityContext.builder().nodeCode("P08").build());
        assertFalse(report.passed());
        assertTrue(report.getScore() < 85);
    }

    @Test
    void legitimateEmptyLawApplyCanPassWithoutCards() {
        var report = new P07QualityEvaluator().evaluate(NodeQualityContext.builder().nodeCode("P07")
                .resultContentItems(0).resultSourceIds(0).resultIssueCoverage(0)
                .resultActionItems(0).resultBoundaryPresent(false).resultLegitimateEmpty(true).build());
        assertTrue(report.passed(), "score=" + report.getScore() + " defects=" + report.getCriticalDefects());
        assertTrue(report.getScore() >= 85);
    }

    @Test
    void legitimateEmptyJudgmentCanPassWithoutSamples() {
        var report = new P06QualityEvaluator().evaluate(NodeQualityContext.builder().nodeCode("P06")
                .resultContentItems(0).resultSourceIds(0).resultIssueCoverage(0)
                .resultActionItems(0).resultBoundaryPresent(false).resultLegitimateEmpty(true).build());
        assertTrue(report.passed(), "score=" + report.getScore() + " defects=" + report.getCriticalDefects());
        assertTrue(report.getScore() >= 85);
    }

    @Test
    void groundedOpinionWithBoundaryCanPass() {
        var report = new P08QualityEvaluator().evaluate(NodeQualityContext.builder().nodeCode("P08")
                .resultContentItems(3).resultSourceIds(2).resultIssueCoverage(2)
                .resultActionItems(1).resultBoundaryPresent(true).build());
        assertTrue(report.passed());
        assertTrue(report.getScore() >= 85);
    }

    @Test
    void evidenceWithToCollectBoundaryCanPass() {
        var report = new P09QualityEvaluator().evaluate(NodeQualityContext.builder().nodeCode("P09")
                .resultContentItems(5).resultSourceIds(2).resultIssueCoverage(2)
                .resultActionItems(3).resultBoundaryPresent(true).build());
        assertTrue(report.passed(), "score=" + report.getScore() + " defects=" + report.getCriticalDefects());
        assertTrue(report.getScore() >= 85);
    }

    @Test
    void evidenceMissingBoundaryFailsEvenWithContent() {
        var report = new P09QualityEvaluator().evaluate(NodeQualityContext.builder().nodeCode("P09")
                .resultContentItems(5).resultSourceIds(2).resultIssueCoverage(2)
                .resultActionItems(3).resultBoundaryPresent(false).build());
        assertFalse(report.passed());
    }

    @Test
    void degradedResultIsNeverAccepted() {
        var report = new P10QualityEvaluator().evaluate(NodeQualityContext.builder().nodeCode("P10")
                .resultContentItems(3).resultSourceIds(2).resultIssueCoverage(2)
                .resultActionItems(1).resultBoundaryPresent(true).degraded(true).build());
        assertFalse(report.passed());
        assertTrue(report.getScore() <= 84);
    }
}
