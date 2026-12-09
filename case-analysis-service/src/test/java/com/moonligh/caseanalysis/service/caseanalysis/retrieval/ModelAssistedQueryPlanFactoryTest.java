package com.moonligh.caseanalysis.service.caseanalysis.retrieval;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.moonligh.caseanalysis.domain.caseanalysis.model.CaseDisputeItem;
import com.moonligh.caseanalysis.domain.caseanalysis.model.CaseOrganizeSnapshot;
import com.moonligh.caseanalysis.domain.caseanalysis.model.LegalRetrievalPlan;
import com.moonligh.caseanalysis.infra.caseanalysis.CaseAnalysisSessionDocument;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class ModelAssistedQueryPlanFactoryTest {

    @Mock
    private QueryPlanModelClient modelClient;

    @Test
    void usesModelRevisionWhenJsonIsValid() {
        when(modelClient.complete(anyString(), anyString())).thenReturn("""
                {"issueType":"PAYMENT_CONDITION","legalQuestion":"买卖合同约定第三人付款为付款条件时卖方主张价款的条件成就认定",
                "statuteQuery":"买卖合同 第三人付款 付款条件 价款请求权",
                "caseQuery":"买卖合同约定第三人付款条件；卖方已交付；买方以第三人未付款抗辩",
                "requiredLegalElements":["付款条件约定","交付状态"],"factRefs":["fact-12"]}
                """);
        ModelAssistedQueryPlanFactory factory = new ModelAssistedQueryPlanFactory(modelClient);
        LegalRetrievalPlan revised = factory.revise(session(), dispute(), rulePlan());
        assertEquals("MODEL_ASSISTED", revised.getMode());
        assertEquals("PAYMENT_CONDITION", revised.getIssueType());
        assertEquals("fact-12", revised.getFactRefs().get(0));
    }

    @Test
    void fallsBackToRuleRecoveryAfterRetryAndShrinkFail() {
        when(modelClient.complete(anyString(), anyString())).thenReturn("卖方应当胜诉 第577条");
        ModelAssistedQueryPlanFactory factory = new ModelAssistedQueryPlanFactory(modelClient);
        LegalRetrievalPlan revised = factory.revise(session(), dispute(), rulePlan());
        assertEquals("RULE_RECOVERY", revised.getMode());
        assertEquals(rulePlan().getStatuteQuery(), revised.getStatuteQuery());
        verify(modelClient, times(3)).complete(anyString(), anyString());
    }

    private static CaseAnalysisSessionDocument session() {
        CaseAnalysisSessionDocument doc = new CaseAnalysisSessionDocument();
        CaseOrganizeSnapshot organize = new CaseOrganizeSnapshot();
        organize.setCauseOfAction("买卖合同纠纷");
        organize.setFacts(List.of("fact-12 已交付"));
        doc.setOrganize(organize);
        return doc;
    }

    private static CaseDisputeItem dispute() {
        CaseDisputeItem item = new CaseDisputeItem();
        item.setId("payment-condition");
        item.setTitle("第三人付款条件是否阻却货款请求");
        return item;
    }

    private static LegalRetrievalPlan rulePlan() {
        LegalRetrievalPlan plan = new LegalRetrievalPlan();
        plan.setIssueType("PAYMENT_CONDITION");
        plan.setLegalQuestion("买卖合同约定第三人付款为付款条件时卖方主张价款的条件成就认定");
        plan.setStatuteQuery("买卖合同 第三人付款 付款条件 价款请求权");
        plan.setCaseQuery("买卖合同约定第三人付款条件；卖方已交付");
        plan.setRequiredLegalElements(java.util.List.of("付款条件约定"));
        plan.setFactRefs(java.util.List.of("fact-12"));
        return plan;
    }
}
