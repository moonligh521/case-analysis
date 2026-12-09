package com.moonligh.caseanalysis.service.caseanalysis.enterprise;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.moonligh.caseanalysis.domain.caseanalysis.enterprise.CaseKnowledgeGraph;
import com.moonligh.caseanalysis.domain.caseanalysis.enterprise.EvidenceFact;
import com.moonligh.caseanalysis.domain.caseanalysis.enterprise.KnowledgeEvent;
import java.util.List;
import org.junit.jupiter.api.Test;

class ContractScenarioCapabilityTest {

    private final ContractScenarioCapability capability = new ContractScenarioCapability();

    @Test
    void debtOnlyDoesNotCreateBreachNoticeGap() {
        CaseKnowledgeGraph graph = baseGraph("对方尚欠合同款1016962.1元，请求支付欠款。");
        graph.setClaims(List.of("请求支付欠款1016962.1元"));
        capability.enrich(graph);
        assertFalse(hasBreachNoticePending(graph));
        assertFalse(ContractScenarioCapability.shouldCheckBreachNotice(graph));
    }

    @Test
    void overdueInterestCreatesBreachNoticeGap() {
        CaseKnowledgeGraph graph = baseGraph("主张逾期付款违约金及资金占用损失。");
        graph.setClaims(List.of("主张逾期付款违约金"));
        capability.enrich(graph);
        assertTrue(hasBreachNoticePending(graph));
    }

    @Test
    void contractNoticeConditionCreatesGap() {
        CaseKnowledgeGraph graph = baseGraph("请求支付合同款。");
        EvidenceFact clause = new EvidenceFact();
        clause.setSourceType("CONTRACT_MATERIAL");
        clause.setQuote("甲方逾期付款的，乙方催告后七日可解除合同。");
        graph.setFacts(List.of(clause));
        capability.enrich(graph);
        assertTrue(hasBreachNoticePending(graph));
    }

    @Test
    void deliveryAndPaymentGapsRemainIndependent() {
        CaseKnowledgeGraph graph = baseGraph("买卖合同已签订，货物已交付，对方未付款。");
        capability.enrich(graph);
        assertTrue(graph.getLegalElements().stream().anyMatch(e ->
                "付款条件与期限".equals(e.getName()) || "履行与交付验收".equals(e.getName())));
        assertFalse(hasBreachNoticePending(graph));
        assertFalse(ContractScenarioCapability.shouldCheckBreachNotice(graph));
    }

    @Test
    void demandLetterCreatesBreachNoticeGap() {
        CaseKnowledgeGraph graph = baseGraph("已发催告函，对方仍未支付。");
        assertTrue(ContractScenarioCapability.shouldCheckBreachNotice(graph));
        capability.enrich(graph);
        assertTrue(graph.getLegalElements().stream().anyMatch(e -> "违约与通知".equals(e.getName())));
    }

    private static CaseKnowledgeGraph baseGraph(String summary) {
        CaseKnowledgeGraph graph = new CaseKnowledgeGraph();
        graph.setCaseId("c-breach");
        graph.setUserSummary(summary);
        KnowledgeEvent event = new KnowledgeEvent();
        event.setDescription(summary);
        graph.setEvents(List.of(event));
        return graph;
    }

    private static boolean hasBreachNoticePending(CaseKnowledgeGraph graph) {
        return graph.getPendingCheckItems().stream().anyMatch(p ->
                p.getMessage() != null && p.getMessage().contains("违约与通知"))
                || graph.getPendingChecks().stream().anyMatch(x -> x.contains("违约与通知"));
    }
}
