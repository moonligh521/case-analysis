package com.moonligh.caseanalysis.service.caseanalysis.quality;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.moonligh.caseanalysis.domain.caseanalysis.model.CaseGuardIssue;
import com.moonligh.caseanalysis.domain.caseanalysis.model.CaseGuardResult;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.Test;

class P11UpstreamRepairPolicyDispositionTest {

    private final QualityIssueClassifier classifier = new QualityIssueClassifier();
    private final P11UpstreamRepairPolicy policy = new P11UpstreamRepairPolicy(classifier);

    @Test
    void externalEvidenceDoesNotAutoRepair() {
        CaseGuardResult guard = new CaseGuardResult();
        guard.setPassed(false);
        guard.setIssueItems(List.of(new CaseGuardIssue(
                "PAYMENT_CONDITION_UNPROVEN", "BLOCK", "paymentPhases.2", "未证明")));
        guard.setRerunPlan(RepairPlanner.enrichPlan(guard, classifier));
        P11UpstreamRepairPolicy.Decision d = policy.decide(guard, null, Set.of());
        assertFalse(d.automatic());
        assertTrue(d.reason().contains("禁止自动") || d.reason().contains("EXTERNAL"));
    }

    @Test
    void emptyShellStillAutoRepairsOnce() {
        CaseGuardResult guard = new CaseGuardResult();
        guard.setPassed(false);
        CaseGuardIssue issue = new CaseGuardIssue("EMPTY_SHELL", "BLOCK", "opinion", "空壳");
        issue.setModule("opinion");
        guard.setIssueItems(List.of(issue));
        guard.setRerunPlan(RepairPlanner.enrichPlan(guard, classifier));
        P11UpstreamRepairPolicy.Decision d = policy.decide(guard, null, Set.of());
        assertTrue(d.automatic());
        assertEquals(List.of(3), d.targetTabs());
    }

    @Test
    void retrievalGapDoesNotAutoRepair() {
        CaseGuardResult guard = new CaseGuardResult();
        guard.setPassed(false);
        CaseGuardIssue issue = new CaseGuardIssue("CITATION_UNRESOLVED", "BLOCK", "lawApply", "未绑定条文");
        issue.setModule("lawApply");
        guard.setIssueItems(List.of(issue));
        guard.setRerunPlan(RepairPlanner.enrichPlan(guard, classifier));
        P11UpstreamRepairPolicy.Decision d = policy.decide(guard, null, Set.of());
        assertFalse(d.automatic());
    }
}
