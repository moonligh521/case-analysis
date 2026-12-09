package com.moonligh.caseanalysis.service.caseanalysis.quality;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.moonligh.caseanalysis.domain.caseanalysis.enums.CriticalDefectCode;
import com.moonligh.caseanalysis.domain.caseanalysis.enums.NodeQualityStatus;
import com.moonligh.caseanalysis.domain.caseanalysis.model.CaseGuardResult;
import com.moonligh.caseanalysis.domain.caseanalysis.model.NodeQualityReport;
import com.moonligh.caseanalysis.infra.caseanalysis.InMemoryCaseAnalysisQualityReportRepository;
import java.time.Instant;
import java.util.List;
import org.junit.jupiter.api.Test;

class FinalNodeQualityReconcilerTest {

    @Test
    void snapshotIssueForcesP06FinalBelow85() {
        InMemoryCaseAnalysisQualityReportRepository repo = new InMemoryCaseAnalysisQualityReportRepository();
        repo.insert(
                NodeQualityReport.builder()
                        .nodeCode("P06")
                        .score(100)
                        .status(NodeQualityStatus.PASSED)
                        .phase("LOCAL")
                        .criticalDefects(List.of())
                        .evaluatedAt(Instant.now())
                        .build(),
                "run-1",
                "step-p06");
        FinalNodeQualityReconciler reconciler =
                new FinalNodeQualityReconciler(repo, new RepairTargetResolver());
        CaseGuardResult guard = new CaseGuardResult();
        P11GuardStatus.addBlock(
                guard,
                "SNAPSHOT_REFERENCE_UNRESOLVED",
                "judgment.similarCases[3].opinion",
                "judgment",
                "judgment.similarCases[3].opinion 出现快照外案号",
                "重跑 P06");

        List<NodeQualityReport> finals = reconciler.reconcile(null, guard, "run-1");
        NodeQualityReport p06 = finals.stream().filter(r -> "P06".equals(r.getNodeCode())).findFirst().orElseThrow();
        assertEquals("FINAL", p06.getPhase());
        assertTrue(p06.getScore() <= 84);
        assertFalse(p06.passed());
        assertEquals(NodeQualityStatus.FAILED, p06.getStatus());
    }

    @Test
    void partyNamePendingVerifyWarnDoesNotCapPassingP03() {
        InMemoryCaseAnalysisQualityReportRepository repo = new InMemoryCaseAnalysisQualityReportRepository();
        repo.insert(
                NodeQualityReport.builder()
                        .nodeCode("P03")
                        .score(92)
                        .status(NodeQualityStatus.PASSED)
                        .phase("LOCAL")
                        .qualityDisposition("PASSED")
                        .criticalDefects(List.of())
                        .evaluatedAt(Instant.now())
                        .build(),
                "run-party",
                "step-p03");
        FinalNodeQualityReconciler reconciler =
                new FinalNodeQualityReconciler(repo, new RepairTargetResolver());
        CaseGuardResult guard = new CaseGuardResult();
        guard.setPassed(true);
        guard.setStatus("PASSED_WITH_WARNINGS");
        var issue = new com.moonligh.caseanalysis.domain.caseanalysis.model.CaseGuardIssue(
                "PARTY_NAME_PENDING_VERIFY",
                "WARN",
                "organize.parties",
                "主体名称待核：材料出现苏州创科");
        issue.setModule("evidence");
        issue.setReRunHint("无需仅为此重跑成果");
        guard.getIssueItems().add(issue);

        List<NodeQualityReport> finals = reconciler.reconcile(null, guard, "run-party");
        NodeQualityReport p03 = finals.stream().filter(r -> "P03".equals(r.getNodeCode())).findFirst().orElseThrow();
        assertEquals("FINAL", p03.getPhase());
        assertTrue(p03.getScore() >= 85, "WARN 主体待核不得把已通过的 P03 FINAL 封到 84, score=" + p03.getScore());
        assertTrue(p03.passed());
        assertEquals(NodeQualityStatus.PASSED, p03.getStatus());
    }

    @Test
    void missingLocalWritesMissingQualityReport() {
        InMemoryCaseAnalysisQualityReportRepository repo = new InMemoryCaseAnalysisQualityReportRepository();
        FinalNodeQualityReconciler reconciler =
                new FinalNodeQualityReconciler(repo, new RepairTargetResolver());
        CaseGuardResult guard = new CaseGuardResult();
        guard.setPassed(true);

        List<NodeQualityReport> finals = reconciler.reconcile(null, guard, "run-missing");
        NodeQualityReport p01 = finals.stream().filter(r -> "P01".equals(r.getNodeCode())).findFirst().orElseThrow();
        assertEquals("FINAL", p01.getPhase());
        assertFalse(p01.passed());
        assertEquals(NodeQualityStatus.FAILED, p01.getStatus());
        assertTrue(p01.getCriticalDefects().stream()
                .anyMatch(d -> d.getCode() == CriticalDefectCode.MISSING_QUALITY_REPORT));
        assertTrue(p01.getScore() < 85);
    }
}
