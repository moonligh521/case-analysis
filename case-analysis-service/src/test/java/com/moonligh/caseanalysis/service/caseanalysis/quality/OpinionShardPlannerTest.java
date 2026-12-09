package com.moonligh.caseanalysis.service.caseanalysis.quality;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.moonligh.caseanalysis.analysis.ContextManifest;
import com.moonligh.caseanalysis.domain.caseanalysis.enums.PaymentConditionStatus;
import com.moonligh.caseanalysis.domain.caseanalysis.model.CaseAnalysisResults;
import com.moonligh.caseanalysis.domain.caseanalysis.model.CaseDisputeItem;
import com.moonligh.caseanalysis.domain.caseanalysis.model.ContractPaymentPhase;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

class OpinionShardPlannerTest {

    private final OpinionShardPlanner planner = new OpinionShardPlanner();
    private final OpinionShardMerger merger = new OpinionShardMerger();

    @Test
    void shardsStayUnderBudgetAndGroupByPaymentPhase() {
        List<ContractPaymentPhase> phases = new ArrayList<>();
        List<CaseDisputeItem> disputes = new ArrayList<>();
        List<String> facts = new ArrayList<>();
        for (int i = 1; i <= 4; i++) {
            ContractPaymentPhase phase = new ContractPaymentPhase();
            phase.setPhase("3." + i);
            phase.setConditions("第" + i + "期付款条件：" + "验收后支付。".repeat(20));
            phase.setConditionStatus(PaymentConditionStatus.UNPROVEN.name());
            phases.add(phase);

            CaseDisputeItem dispute = new CaseDisputeItem();
            dispute.setId("d-" + i);
            dispute.setTitle("第" + i + "期是否到期");
            dispute.setElaboration("详细阐述".repeat(30));
            dispute.setPaymentPhaseNos(List.of("3." + i));
            disputes.add(dispute);
            facts.add("关键事实" + i + "：" + "证据描述".repeat(10));
        }

        ResultInputSnapshot input = new ResultInputSnapshot(
                "rev",
                Map.of(),
                List.of(),
                List.of(),
                phases,
                disputes,
                facts,
                List.of("anchor-1", "anchor-2"),
                List.of("民法典第509条", "民法典第577条"),
                List.of("类案摘要甲", "类案摘要乙", "类案摘要丙"),
                List.of(),
                List.of());

        int maxChars = ContextManifest.TAB_BUDGET_CHARS;
        List<ResultShard> shards = planner.plan(input, maxChars);
        assertTrue(shards.size() >= 4);
        int limit = (int) (maxChars * 0.85);
        for (ResultShard shard : shards) {
            assertTrue(shard.estimatedChars() <= limit + 1, "shard over budget: " + shard.shardId());
            assertTrue(shard.groupKey().startsWith("payment:") || shard.groupKey().startsWith("issue:"));
            assertFalse(shard.payload().contains("类案摘要丙")); // ≤2 case summaries
            if (shard.groupKey().startsWith("payment:")) {
                assertTrue(shard.payload().contains("clause="), "phase shard must keep full clause");
            }
        }
    }

    @Test
    void mergeNeverUpgradesUnprovenOrConflicted() {
        assertEquals(
                PaymentConditionStatus.UNPROVEN,
                merger.mergeConditionStatus(
                        PaymentConditionStatus.UNPROVEN, PaymentConditionStatus.CONDITION_PROVEN));
        assertEquals(
                PaymentConditionStatus.CONFLICTED,
                merger.mergeConditionStatus(
                        PaymentConditionStatus.CONDITION_PROVEN, PaymentConditionStatus.CONFLICTED));
        assertEquals(
                PaymentConditionStatus.CONFLICTED,
                merger.mergeConditionStatus(
                        PaymentConditionStatus.UNPROVEN, PaymentConditionStatus.CONFLICTED));

        ShardResult a = ShardResult.ok(
                "a",
                "{\"title\":\"a\"}",
                List.of(Map.of("heading", "a", "body", "x")),
                Map.of("3.1", PaymentConditionStatus.UNPROVEN),
                1);
        ShardResult b = ShardResult.ok(
                "b",
                "{\"title\":\"b\"}",
                List.of(Map.of("heading", "b", "body", "y")),
                Map.of("3.1", PaymentConditionStatus.CONDITION_PROVEN),
                1);
        CaseAnalysisResults.OpinionBlock merged = merger.merge(List.of(a, b));
        assertTrue(merged.getSections().size() >= 2);
        @SuppressWarnings("unchecked")
        Map<String, String> statuses =
                (Map<String, String>) merged.getSections().get(0).get("conditionStatuses");
        assertEquals(PaymentConditionStatus.UNPROVEN.name(), statuses.get("3.1"));
    }
}
