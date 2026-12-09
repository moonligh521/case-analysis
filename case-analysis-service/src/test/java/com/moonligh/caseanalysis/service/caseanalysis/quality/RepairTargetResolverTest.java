package com.moonligh.caseanalysis.service.caseanalysis.quality;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.moonligh.caseanalysis.domain.caseanalysis.model.CaseGuardIssue;
import com.moonligh.caseanalysis.domain.caseanalysis.model.CaseGuardResult;
import org.junit.jupiter.api.Test;

class RepairTargetResolverTest {

    private final RepairTargetResolver resolver = new RepairTargetResolver();

    @Test
    void snapshotViolationOnJudgmentRoutesToP06NotP09() {
        CaseGuardIssue issue = new CaseGuardIssue(
                "SNAPSHOT_REFERENCE_UNRESOLVED",
                "BLOCK",
                "judgment.similarCases[3].opinion",
                "judgment.similarCases[3].opinion 出现快照外案号: (2021)桂0981民初3232号");
        issue.setModule("judgment");
        assertEquals("P06", resolver.resolvePrimaryNode(issue));
        assertEquals("P06", RepairPlanner.nodeOf(issue));

        CaseGuardResult guard = new CaseGuardResult();
        P11GuardStatus.addBlock(
                guard,
                "SNAPSHOT_REFERENCE_UNRESOLVED",
                "judgment.similarCases[3].opinion",
                "judgment",
                issue.getMessage(),
                "重跑 P06");
        assertEquals("P06", guard.getRerunPlan().get(0).get("node"));
        assertFalse(guard.getRerunPlan().stream().anyMatch(r -> "P09".equals(r.get("node"))));
    }

    @Test
    void fieldPathFromViolationExtractsPath() {
        assertEquals(
                "judgment.similarCases[3].opinion",
                RepairTargetResolver.fieldPathFromViolation(
                        "judgment.similarCases[3].opinion 出现快照外案号: (2021)桂0981民初3232号"));
        assertEquals("judgment", RepairTargetResolver.moduleFromFieldPath("judgment.similarCases[3].opinion"));
    }

    @Test
    void evidenceClassificationStillTargetsP09() {
        CaseGuardIssue issue = new CaseGuardIssue(
                "EVIDENCE_CLASSIFICATION_ONLY", "BLOCK", "evidence.existing", "证据分类错误");
        issue.setModule("evidence");
        assertEquals("P09", resolver.resolvePrimaryNode(issue));
    }
}
