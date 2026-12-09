package com.moonligh.caseanalysis.service.caseanalysis.quality;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.moonligh.caseanalysis.domain.caseanalysis.enums.CriticalDefectCode;
import com.moonligh.caseanalysis.domain.caseanalysis.enums.RepairTarget;
import com.moonligh.caseanalysis.domain.caseanalysis.model.CaseGuardIssue;
import com.moonligh.caseanalysis.domain.caseanalysis.model.CaseGuardResult;
import com.moonligh.caseanalysis.domain.caseanalysis.model.CriticalDefect;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.Test;

/** 结果50：主体 WARN 不得全链自动重跑；P10 空响应仅定向 P10。 */
class Result50RepairRoutingTest {

    private final QualityIssueClassifier classifier = new QualityIssueClassifier();
    private final P11UpstreamRepairPolicy policy = new P11UpstreamRepairPolicy(classifier);

    @Test
    void partyNamePendingVerifyIsManualNotFullChain() {
        CaseGuardResult guard = new CaseGuardResult();
        guard.setPassed(false);
        guard.setIssueItems(List.of(new CaseGuardIssue(
                "PARTY_NAME_PENDING_VERIFY",
                "WARN",
                "organize.parties",
                "主体名称待核：苏州创科")));
        guard.setRerunPlan(RepairPlanner.enrichPlan(guard, classifier));
        assertTrue(guard.getRerunPlan().isEmpty());

        P11UpstreamRepairPolicy.Decision d = policy.decide(guard, null, Set.of());
        assertFalse(d.automatic());

        List<Map<String, String>> fromDefect = policy.planFromCriticalDefects(List.of(
                CriticalDefect.builder()
                        .code(CriticalDefectCode.PARTY_POLLUTION)
                        .message("主体名称待核")
                        .fieldPath("organize.parties")
                        .build()));
        assertEquals(RepairTarget.MANUAL_REQUIRED, policy.targetOf(CriticalDefectCode.PARTY_POLLUTION));
        assertTrue(fromDefect.stream().allMatch(r -> "MANUAL".equals(r.get("repairKind"))));
        assertTrue(fromDefect.stream().noneMatch(r -> "P06".equals(r.get("node")) || "P10".equals(r.get("node"))));
    }

    @Test
    void p10EmptyResponsePlansOnlyP10() {
        List<Map<String, String>> plan = policy.planFromCriticalDefects(List.of(
                CriticalDefect.builder()
                        .code(CriticalDefectCode.RESULT_TAB_FAILED)
                        .message("P10 MODEL_EMPTY_RESPONSE 降级")
                        .fieldPath("extend")
                        .build()));
        assertEquals(1, plan.size());
        assertEquals("P10", plan.get(0).get("node"));
        assertEquals(RepairTarget.P10_ONLY.name(), plan.get(0).get("repairTarget"));
        assertEquals("AUTO", plan.get(0).get("repairKind"));
    }

    @Test
    void blockedQualityDoesNotAutoRepair() {
        CaseGuardResult guard = new CaseGuardResult();
        guard.setPassed(false);
        CaseGuardIssue issue = new CaseGuardIssue(
                "BLOCKED_QUALITY", "BLOCK", "P03", "P03 final quality=84 <85，不得发布");
        issue.setModule("P03");
        guard.setIssueItems(List.of(issue));
        guard.setRerunPlan(RepairPlanner.enrichPlan(guard, classifier));
        assertTrue(guard.getRerunPlan().isEmpty());
        assertFalse(policy.decide(guard, null, Set.of()).automatic());
    }
}
