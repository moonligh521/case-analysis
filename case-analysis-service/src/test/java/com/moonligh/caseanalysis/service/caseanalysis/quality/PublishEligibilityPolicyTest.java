package com.moonligh.caseanalysis.service.caseanalysis.quality;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.moonligh.caseanalysis.domain.caseanalysis.enums.AnalysisDeadlineStatus;
import com.moonligh.caseanalysis.domain.caseanalysis.enums.NodeQualityStatus;
import com.moonligh.caseanalysis.domain.caseanalysis.model.CaseGuardResult;
import com.moonligh.caseanalysis.domain.caseanalysis.model.CaseGuardIssue;
import com.moonligh.caseanalysis.domain.caseanalysis.model.NodeQualityReport;
import com.moonligh.caseanalysis.domain.caseanalysis.model.ResultTabMeta;
import com.moonligh.caseanalysis.infra.caseanalysis.CaseAnalysisSessionDocument;
import com.moonligh.caseanalysis.infra.caseanalysis.InMemoryCaseAnalysisQualityReportRepository;
import com.moonligh.caseanalysis.service.caseanalysis.CaseAnalysisResultVersionSupport;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

class PublishEligibilityPolicyTest {

    private final PublishEligibilityPolicy policy = new PublishEligibilityPolicy();

    @Test
    void result49PatternBlocksWhenP03AndP10Below85EvenIfGuardWasTrue() {
        CaseGuardResult guard = new CaseGuardResult();
        guard.setPassed(true);
        guard.setStatus("PASSED_WITH_WARNINGS");

        List<NodeQualityReport> finals = List.of(
                report("P02", 100, true),
                report("P03", 84, false),
                report("P04", 100, true),
                report("P05", 100, true),
                report("P06", 100, true),
                report("P07", 100, true),
                report("P08", 100, true),
                report("P09", 100, true),
                report("P10", 84, false),
                report("P11", 70, false));

        PublishEligibilityPolicy.Decision d =
                policy.evaluate(guard, finals, AnalysisDeadlineStatus.NORMAL, Map.of());
        assertFalse(d.publishable());
        assertEquals("BLOCKED_QUALITY", d.blockedCode());
        assertEquals("BLOCKED", d.publishStatus());
    }

    @Test
    void degradedExtendTabBlocksPublish() {
        CaseGuardResult guard = new CaseGuardResult();
        guard.setPassed(true);
        ResultTabMeta extend = new ResultTabMeta();
        extend.setStatus(CaseAnalysisResultVersionSupport.STATUS_COMPLETED);
        extend.setBusinessStatus(CaseAnalysisResultVersionSupport.BUSINESS_DEGRADED);
        extend.setOutcome("DEGRADED");
        Map<String, ResultTabMeta> meta = new LinkedHashMap<>();
        meta.put("extend", extend);

        List<NodeQualityReport> finals = PublishEligibilityPolicy.REQUIRED_NODES.stream()
                .map(n -> report(n, 100, true))
                .toList();
        PublishEligibilityPolicy.Decision d =
                policy.evaluate(guard, finals, AnalysisDeadlineStatus.NORMAL, meta);
        assertFalse(d.publishable());
        assertEquals("BLOCKED_DEGRADED", d.blockedCode());
    }

    @Test
    void blockerIssueIsNonPublishableEvenIfPassedFlagIsContradictory() {
        CaseGuardResult guard = new CaseGuardResult();
        guard.setPassed(true);
        guard.setIssueItems(List.of(new CaseGuardIssue(
                "DETERMINISTIC_BLOCKER", "BLOCK", "issue-1", "确定性阻断")));
        List<NodeQualityReport> finals = PublishEligibilityPolicy.REQUIRED_NODES.stream()
                .map(n -> report(n, 100, true))
                .toList();

        PublishEligibilityPolicy.Decision d =
                policy.evaluate(guard, finals, AnalysisDeadlineStatus.NORMAL, Map.of());

        assertFalse(d.publishable());
        assertEquals("BLOCKED_GUARD", d.blockedCode());
    }

    private static NodeQualityReport report(String node, int score, boolean passed) {
        return NodeQualityReport.builder()
                .nodeCode(node)
                .score(score)
                .status(passed ? NodeQualityStatus.PASSED : NodeQualityStatus.FAILED)
                .phase(FinalNodeQualityReconciler.PHASE_FINAL)
                .criticalDefects(List.of())
                .evaluatedAt(Instant.now())
                .build();
    }
}

class Result49BatchARegressionTest {

    @Test
    void qualityFailureForcesGuardPassedFalseAndPublishBlocked() {
        InMemoryCaseAnalysisQualityReportRepository repo = new InMemoryCaseAnalysisQualityReportRepository();
        for (String node : List.of("P03", "P04", "P05", "P06", "P07", "P08", "P09", "P10", "P11")) {
            int score = "P03".equals(node) || "P10".equals(node) ? 84 : ("P11".equals(node) ? 70 : 100);
            repo.insert(
                    NodeQualityReport.builder()
                            .nodeCode(node)
                            .score(score)
                            .status(score >= 85 ? NodeQualityStatus.PASSED : NodeQualityStatus.FAILED)
                            .phase("LOCAL")
                            .criticalDefects(List.of())
                            .evaluatedAt(Instant.now())
                            .build(),
                    "run-49",
                    "step-" + node);
        }
        FinalNodeQualityReconciler reconciler =
                new FinalNodeQualityReconciler(repo, new RepairTargetResolver());
        CaseGuardResult guard = new CaseGuardResult();
        guard.setPassed(true);
        guard.setStatus("PASSED_WITH_WARNINGS");
        guard.setIssueItems(new java.util.ArrayList<>());
        guard.setIssues(new java.util.ArrayList<>());

        List<NodeQualityReport> finals = reconciler.reconcile(null, guard, "run-49");
        reconciler.applyQualityFailuresToGuard(guard, finals);

        assertFalse(Boolean.TRUE.equals(guard.getPassed()));
        assertEquals("BLOCKED", guard.getStatus());
        assertTrue(guard.getIssueItems().stream().anyMatch(i -> "BLOCKED_QUALITY".equals(i.getCode())));

        ResultTabMeta extend = new ResultTabMeta();
        extend.setBusinessStatus(CaseAnalysisResultVersionSupport.BUSINESS_DEGRADED);
        Map<String, ResultTabMeta> meta = Map.of("extend", extend);

        PublishEligibilityPolicy policy = new PublishEligibilityPolicy();
        PublishEligibilityPolicy.Decision d =
                policy.evaluate(guard, finals, AnalysisDeadlineStatus.NORMAL, meta);
        assertFalse(d.publishable());
        assertEquals("BLOCKED", d.publishStatus());

        P11UpstreamRepairPolicy repairPolicy = new P11UpstreamRepairPolicy(new QualityIssueClassifier());
        P11SafetyProperties props = new P11SafetyProperties();
        P11SafetyGate gate = new P11SafetyGate(props, repo, repairPolicy, policy);
        CaseAnalysisSessionDocument doc = new CaseAnalysisSessionDocument();
        gate.finalizePublish(doc, finals, AnalysisDeadlineStatus.NORMAL, guard, meta);
        assertFalse(Boolean.TRUE.equals(doc.getPublishable()));
        assertEquals("BLOCKED", doc.getPublishStatus());
    }
}
