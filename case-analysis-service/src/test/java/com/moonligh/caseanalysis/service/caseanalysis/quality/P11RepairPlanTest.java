package com.moonligh.caseanalysis.service.caseanalysis.quality;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.moonligh.caseanalysis.domain.caseanalysis.enums.AnalysisDeadlineStatus;
import com.moonligh.caseanalysis.domain.caseanalysis.enums.CriticalDefectCode;
import com.moonligh.caseanalysis.domain.caseanalysis.enums.NodeQualityStatus;
import com.moonligh.caseanalysis.domain.caseanalysis.enums.RepairTarget;
import com.moonligh.caseanalysis.domain.caseanalysis.model.CaseGuardResult;
import com.moonligh.caseanalysis.domain.caseanalysis.model.CriticalDefect;
import com.moonligh.caseanalysis.domain.caseanalysis.model.NodeQualityReport;
import com.moonligh.caseanalysis.infra.caseanalysis.CaseAnalysisSessionDocument;
import com.moonligh.caseanalysis.infra.caseanalysis.InMemoryCaseAnalysisQualityReportRepository;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class P11RepairPlanTest {

    private P11UpstreamRepairPolicy policy;
    private P11SafetyGate safetyGate;

    @BeforeEach
    void setUp() {
        policy = new P11UpstreamRepairPolicy(new QualityIssueClassifier());
        P11SafetyProperties props = new P11SafetyProperties();
        props.setSafetyGateEnabled(true);
        props.setBlockModelAuditOnCriticalPath(true);
        safetyGate = new P11SafetyGate(
                props, new InMemoryCaseAnalysisQualityReportRepository(), policy, new PublishEligibilityPolicy());
    }

    @Test
    void defectOnlyRerunsTargetNodes() {
        assertEquals(RepairTarget.MANUAL_REQUIRED, policy.targetOf(CriticalDefectCode.PARTY_POLLUTION));
        assertEquals(List.of(), policy.nodesToRerun(CriticalDefectCode.PARTY_POLLUTION, null));

        assertEquals(RepairTarget.P09_ONLY, policy.targetOf(CriticalDefectCode.ATTACHMENT_COVERAGE_MISSING));
        assertEquals(List.of("P09"), policy.nodesToRerun(CriticalDefectCode.ATTACHMENT_COVERAGE_MISSING, "evidence"));

        assertEquals(RepairTarget.FAILED_TAB_ONLY, policy.targetOf(CriticalDefectCode.RESULT_TAB_FAILED));
        assertEquals(List.of("P08"), policy.nodesToRerun(CriticalDefectCode.RESULT_TAB_FAILED, "opinion"));

        assertFalse(policy.nodesToRerun(CriticalDefectCode.ATTACHMENT_COVERAGE_MISSING, null).contains("P03"));
        assertFalse(policy.nodesToRerun(CriticalDefectCode.RESULT_TAB_FAILED, "opinion").contains("P05"));
    }

    @Test
    void repairRevisionIsFrozenInIdempotentKey() {
        String key1 = P11UpstreamRepairWorker.idempotentKey("s1", "rev-A", "PARTY_POLLUTION", "P03", 1);
        String key2 = P11UpstreamRepairWorker.idempotentKey("s1", "rev-A", "PARTY_POLLUTION", "P03", 1);
        String keyOtherRev = P11UpstreamRepairWorker.idempotentKey("s1", "rev-B", "PARTY_POLLUTION", "P03", 1);
        assertEquals(key1, key2);
        assertFalse(key1.equals(keyOtherRev));

        CaseAnalysisSessionDocument doc = new CaseAnalysisSessionDocument();
        doc.setSessionId("s1");
        doc.setRetrievalRunId("retrieval-1");
        doc.setResultVersion(2);
        String frozen = P11UpstreamRepairWorker.freezeInputRevision(doc, "audit-rev-frozen");
        assertEquals("audit-rev-frozen", frozen);
    }

    @Test
    void publishableOnlyWhenAllPassedAndNotTimeout() {
        List<NodeQualityReport> reports = allPassedReports();
        CaseAnalysisSessionDocument doc = new CaseAnalysisSessionDocument();
        CaseGuardResult guard = new CaseGuardResult();
        guard.setPassed(true);

        P11SafetyGate.PublishOutcome ok =
                safetyGate.finalizePublish(doc, reports, AnalysisDeadlineStatus.NORMAL, guard);
        assertTrue(ok.publishable());
        assertTrue(Boolean.TRUE.equals(doc.getPublishable()));

        P11SafetyGate.PublishOutcome timeout =
                safetyGate.finalizePublish(doc, reports, AnalysisDeadlineStatus.TIMEOUT_300S, guard);
        assertFalse(timeout.publishable());
        assertEquals("BLOCKED_TIMEOUT", timeout.blockedCode());

        List<NodeQualityReport> withDefect = new ArrayList<>(reports);
        withDefect.set(
                2,
                NodeQualityReport.builder()
                        .nodeCode("P03")
                        .score(70)
                        .status(NodeQualityStatus.FAILED)
                        .criticalDefects(List.of(CriticalDefect.builder()
                                .code(CriticalDefectCode.PARTY_POLLUTION)
                                .message("主体污染")
                                .fieldPath("organize.parties")
                                .build()))
                        .build());
        P11SafetyGate.PublishOutcome failed =
                safetyGate.finalizePublish(doc, withDefect, AnalysisDeadlineStatus.NORMAL, guard);
        assertFalse(failed.publishable());
        List<Map<String, String>> plan = failed.repairPlan();
        // 主体污染改为 MANUAL_REQUIRED，不得扩写 P03–P10 自动重跑
        assertTrue(plan.stream().anyMatch(r -> "MANUAL".equals(r.get("repairKind"))
                || RepairTarget.MANUAL_REQUIRED.name().equals(r.get("repairTarget"))));
        assertFalse(plan.stream().anyMatch(r -> "P08".equals(r.get("node")) && "REGENERATE_ONCE".equals(r.get("disposition"))));
        assertFalse(plan.stream().anyMatch(r -> "P01".equals(r.get("node"))));
    }

    private static List<NodeQualityReport> allPassedReports() {
        List<NodeQualityReport> list = new ArrayList<>();
        for (String node : List.of("P01", "P02", "P03", "P04", "P05", "P06", "P07", "P08", "P09", "P10", "P11")) {
            list.add(NodeQualityReport.builder()
                    .nodeCode(node)
                    .score(90)
                    .status(NodeQualityStatus.PASSED)
                    .phase(FinalNodeQualityReconciler.PHASE_FINAL)
                    .criticalDefects(List.of())
                    .build());
        }
        return list;
    }
}
