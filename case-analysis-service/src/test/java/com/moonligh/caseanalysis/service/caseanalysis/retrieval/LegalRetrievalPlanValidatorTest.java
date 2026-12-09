package com.moonligh.caseanalysis.service.caseanalysis.retrieval;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertThrows;

import com.moonligh.caseanalysis.domain.caseanalysis.model.LegalRetrievalPlan;
import java.util.List;
import org.junit.jupiter.api.Test;

class LegalRetrievalPlanValidatorTest {

    @Test
    void acceptsValidRulePlan() {
        LegalRetrievalPlan plan = basePlan();
        assertDoesNotThrow(() -> LegalRetrievalPlanValidator.validate(plan));
    }

    @Test
    void rejectsMissingIssueId() {
        LegalRetrievalPlan plan = basePlan();
        plan.setIssueId(" ");
        assertThrows(IllegalArgumentException.class, () -> LegalRetrievalPlanValidator.validate(plan));
    }

    @Test
    void rejectsMissingQueries() {
        LegalRetrievalPlan plan = basePlan();
        plan.setStatuteQuery("");
        plan.setCaseQuery("");
        assertThrows(IllegalArgumentException.class, () -> LegalRetrievalPlanValidator.validate(plan));
    }

    @Test
    void rejectsOverBudgetQueries() {
        LegalRetrievalPlan plan = basePlan();
        plan.setStatuteQuery("x".repeat(241));
        assertThrows(IllegalArgumentException.class, () -> LegalRetrievalPlanValidator.validate(plan));
    }

    @Test
    void capToBudgetMakesOverlongQueryValid() {
        LegalRetrievalPlan plan = basePlan();
        plan.setStatuteQuery("买卖合同 " + "噪声".repeat(200));
        plan.setCaseQuery("类案 " + "事实".repeat(400));
        LegalRetrievalPlanValidator.capToBudget(plan);
        assertDoesNotThrow(() -> LegalRetrievalPlanValidator.validate(plan));
    }

    @Test
    void rejectsUnknownFactRefs() {
        LegalRetrievalPlan plan = basePlan();
        plan.setFactRefs(List.of("fact-missing"));
        assertThrows(IllegalArgumentException.class,
                () -> LegalRetrievalPlanValidator.validate(plan, List.of("fact-12")));
    }

    @Test
    void rejectsConclusionWords() {
        LegalRetrievalPlan plan = basePlan();
        plan.setLegalQuestion("卖方应当胜诉并判决支持价款请求");
        assertThrows(IllegalArgumentException.class, () -> LegalRetrievalPlanValidator.validate(plan));
    }

    @Test
    void rejectsArticleNumbersInStatuteQuery() {
        LegalRetrievalPlan plan = basePlan();
        plan.setStatuteQuery("买卖合同 第577条 价款");
        assertThrows(IllegalArgumentException.class, () -> LegalRetrievalPlanValidator.validate(plan));
    }

    @Test
    void rejectsTooManyStatuteKeywords() {
        LegalRetrievalPlan plan = basePlan();
        plan.setStatuteQuery("买卖 合同 第三人 付款 条件 价款 请求权 违约 解除 利息");
        assertThrows(IllegalArgumentException.class, () -> LegalRetrievalPlanValidator.validate(plan));
    }

    private static LegalRetrievalPlan basePlan() {
        LegalRetrievalPlan plan = new LegalRetrievalPlan();
        plan.setIssueId("payment-condition");
        plan.setLegalQuestion("买卖合同约定第三人付款为付款条件时卖方主张价款的条件成就认定");
        plan.setStatuteQuery("买卖合同 第三人付款 付款条件 价款请求权");
        plan.setCaseQuery("买卖合同约定第三人付款条件；卖方已交付；买方以第三人未付款抗辩支付货款");
        plan.setFactRefs(List.of("fact-12"));
        return plan;
    }
}
