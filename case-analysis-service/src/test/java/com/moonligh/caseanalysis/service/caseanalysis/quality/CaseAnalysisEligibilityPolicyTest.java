package com.moonligh.caseanalysis.service.caseanalysis.quality;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.moonligh.consult.framework.runtime.quality.EligibilityDecision;
import com.moonligh.consult.framework.runtime.quality.QualityFinding;
import com.moonligh.consult.framework.runtime.quality.FindingSeverity;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

class CaseAnalysisEligibilityPolicyTest {

    @Test
    void findingsCannotOverrideDomainPublishDecision() {
        CaseAnalysisEligibilityPolicy policy = new CaseAnalysisEligibilityPolicy();
        PublishEligibilityPolicy.Decision published =
                new PublishEligibilityPolicy.Decision(true, null, "PUBLISHED");
        EligibilityDecision decision = policy.evaluate(published, List.of(new QualityFinding(
                "f1", "GOLD_FAIL", FindingSeverity.BLOCK, null, null, Map.of(), "gold")));
        assertTrue(decision.eligible());
        assertEquals("PUBLISHED", decision.status());
    }

    @Test
    void blockedDomainDecisionStaysBlocked() {
        CaseAnalysisEligibilityPolicy policy = new CaseAnalysisEligibilityPolicy();
        PublishEligibilityPolicy.Decision blocked =
                new PublishEligibilityPolicy.Decision(false, "BLOCKED_GUARD", "BLOCKED");
        EligibilityDecision decision = policy.evaluate(blocked, List.of());
        assertEquals("BLOCKED_GUARD", decision.blockedCode());
    }
}
