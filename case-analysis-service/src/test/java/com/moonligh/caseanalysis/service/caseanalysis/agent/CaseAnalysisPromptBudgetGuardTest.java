package com.moonligh.caseanalysis.service.caseanalysis.agent;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class CaseAnalysisPromptBudgetGuardTest {

    private final CaseAnalysisPromptBudgetGuard guard = new CaseAnalysisPromptBudgetGuard();

    @Test
    void countsFinalRequestPartsAndRejectsOverBudget() {
        var decision = guard.check("P03", "系统规则".repeat(700), "schema".repeat(100),
                "材料".repeat(8000), 1, true);
        assertFalse(decision.approved());
        assertTrue(((Number) decision.detail().get("totalTokens")).intValue()
                > CaseAnalysisPromptBudgetGuard.HARD_LIMIT);
    }

    @Test
    void acceptsBoundedNodeContext() {
        var decision = guard.check("P05", "规则".repeat(900), "schema".repeat(200),
                "事实".repeat(2700), 0, false);
        assertTrue(decision.approved());
    }
}
