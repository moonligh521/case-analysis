package com.moonligh.caseanalysis.service.caseanalysis.quality;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.moonligh.caseanalysis.domain.caseanalysis.model.CaseGuardIssue;
import com.moonligh.caseanalysis.domain.caseanalysis.model.CaseGuardResult;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

class RepairPlannerTest {

    @Test
    void attachmentFactLostIsExternalAndNotOnRerunPlan() {
        CaseGuardResult guard = new CaseGuardResult();
        P11GuardStatus.addBlock(
                guard,
                "ATTACHMENT_FACT_LOST",
                "evidence.existing",
                "P03",
                "已确认附件未进入证据台账",
                "请重建材料同步与 P03");

        assertTrue(guard.getRerunPlan() == null || guard.getRerunPlan().isEmpty());
        assertTrue(RepairPlanner.targetTabs(guard).isEmpty());
        assertEquals("P03", RepairPlanner.nodeOf(guard.getIssueItems().get(0)));
    }

    @Test
    void evidenceClassificationOnlyTargetsP09() {
        CaseGuardResult guard = new CaseGuardResult();
        P11GuardStatus.addBlock(
                guard,
                "EVIDENCE_CLASSIFICATION_ONLY",
                "evidence.existing",
                "evidence",
                "证据分类错误",
                "请重新生成证据清单");

        assertEquals("P09", guard.getRerunPlan().get(0).get("node"));
    }

    @Test
    void incompletePaymentPlanRepairsP03ThenRerunsEveryDependentResult() {
        CaseGuardResult guard = new CaseGuardResult();
        P11GuardStatus.addBlock(
                guard,
                "P03_PAYMENT_PHASE_INCOMPLETE",
                "organize.paymentPhases",
                "P03",
                "付款计划缺少逐期必需字段",
                "先修复 P03 再重跑依赖成果");

        assertEquals(List.of("P03", "P06", "P07", "P08", "P09", "P10"),
                guard.getRerunPlan().stream().map(row -> row.get("node")).toList());
        assertTrue(guard.getRerunPlan().stream()
                .filter(row -> !"P03".equals(row.get("node")))
                .allMatch(row -> "P03".equals(row.get("prerequisites"))));
        assertTrue(RepairPlanner.targetTabs(guard).containsAll(List.of(1, 2, 3, 4, 5)));
    }

    @Test
    void factProjectionStalePatchTargetsP04Only() {
        CaseGuardResult guard = new CaseGuardResult();
        guard.setIssueItems(new ArrayList<>());
        CaseGuardIssue issue = new CaseGuardIssue(
                "FACT_PROJECTION_STALE",
                "PATCH",
                "disputes",
                "争议焦点改写后仍残留未提供表述");
        issue.setModule("dispute");
        guard.getIssueItems().add(issue);

        List<String> nodes = RepairPlanner.enrichPlan(guard).stream()
                .map(row -> row.get("node"))
                .toList();
        assertEquals("P04", RepairPlanner.nodeOf(issue));
        assertEquals(List.of("P04"), nodes);
        assertTrue(nodes.stream().noneMatch(node ->
                List.of("P05", "P06", "P07", "P08", "P09", "P10").contains(node)));
        assertTrue(RepairPlanner.targetTabs(guard).isEmpty());
    }

    @Test
    void auditUnavailableWarnDoesNotRerunResultNodes() {
        CaseGuardResult guard = new CaseGuardResult();
        guard.setIssueItems(new ArrayList<>());
        CaseGuardIssue issue = new CaseGuardIssue(
                "AUDIT_UNAVAILABLE",
                "WARN",
                "guard",
                "P11 模型审计不可用，已改用确定性 Gate；成果未重跑");
        issue.setModule("results");
        guard.getIssueItems().add(issue);

        List<String> nodes = RepairPlanner.enrichPlan(guard).stream()
                .map(row -> row.get("node"))
                .toList();
        assertEquals("", RepairPlanner.nodeOf(issue));
        assertTrue(nodes.stream().noneMatch(node ->
                List.of("P06", "P07", "P08", "P09", "P10").contains(node)));
    }

    @Test
    void snapshotJudgmentRoutesToP06InEnrichPlan() {
        CaseGuardResult guard = new CaseGuardResult();
        P11GuardStatus.addBlock(
                guard,
                "SNAPSHOT_REFERENCE_UNRESOLVED",
                "judgment.similarCases[3].opinion",
                "judgment",
                "judgment.similarCases[3].opinion 出现快照外案号",
                "重跑 P06");
        assertEquals("P06", RepairPlanner.nodeOf(guard.getIssueItems().get(0)));
        assertEquals("P06", guard.getRerunPlan().get(0).get("node"));
    }

    @Test
    void deterministicRepairStepWinsAsEarliestStage() {
        CaseGuardIssue issue = new CaseGuardIssue(
                "CONTRACT_PAYMENT_DUE_UNSUPPORTED_CONDITION",
                "BLOCK",
                "condition",
                "付款条件无依据");
        issue.setRepairStep("STEP3/P04/P05");
        issue.setRelatedIds(List.of("condition", "due"));

        assertEquals("P04", RepairPlanner.nodeOf(issue));
    }

    @Test
    void resultRepairTargetsSpecificProjectionNode() {
        CaseGuardIssue issue = new CaseGuardIssue(
                "RESULT_CONCLUSION_CONTRADICTION", "BLOCK", "opinion.sections", "投影矛盾");
        issue.setRepairStep("STEP4/P08");
        assertEquals("P08", RepairPlanner.nodeOf(issue));
        CaseGuardResult guard = new CaseGuardResult();
        guard.setIssueItems(List.of(issue));
        assertEquals("P08", RepairPlanner.enrichPlan(guard).get(0).get("node"));
    }
}
