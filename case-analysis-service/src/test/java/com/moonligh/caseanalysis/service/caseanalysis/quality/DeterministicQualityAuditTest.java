package com.moonligh.caseanalysis.service.caseanalysis.quality;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.moonligh.caseanalysis.domain.caseanalysis.model.CaseGuardResult;
import java.util.List;
import org.junit.jupiter.api.Test;

class DeterministicQualityAuditTest {

    @Test
    void emptySeedIsWarningNotBlock() {
        CaseGuardResult guard = DeterministicQualityAudit.emptySeed();
        P11GuardStatus.apply(guard);
        assertEquals("AUDIT_UNAVAILABLE", guard.getIssueItems().get(0).getCode());
        assertEquals("WARN", guard.getIssueItems().get(0).getSeverity());
        assertTrue(Boolean.TRUE.equals(guard.getPassed()));
        assertEquals("PASSED_WITH_WARNINGS", guard.getStatus());
        assertTrue(guard.getRerunPlan() == null || guard.getRerunPlan().isEmpty()
                || guard.getRerunPlan().stream().noneMatch(row ->
                        List.of("P06", "P07", "P08", "P09", "P10").contains(row.get("node"))));
    }
}
