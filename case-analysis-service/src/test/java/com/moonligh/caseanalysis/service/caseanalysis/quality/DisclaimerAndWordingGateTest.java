package com.moonligh.caseanalysis.service.caseanalysis.quality;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.moonligh.caseanalysis.domain.caseanalysis.model.CaseAnalysisResults;
import com.moonligh.caseanalysis.domain.caseanalysis.model.CaseGuardIssue;
import com.moonligh.caseanalysis.domain.caseanalysis.model.CaseGuardResult;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

class DisclaimerAndWordingGateTest {

    @Test
    void scrubsAbsoluteAsWarnKeepsPassed() {
        CaseAnalysisResults results = new CaseAnalysisResults();
        Map<String, Object> sec = new LinkedHashMap<>();
        sec.put("h", "结论");
        sec.put("body", "原告必然胜诉，建议起诉。");
        results.getOpinion().setSections(new ArrayList<>(List.of(sec)));
        CaseGuardResult guard = new CaseGuardResult();
        guard.setPassed(true);
        new DisclaimerAndWordingGate().enforce(results, guard);
        String body = String.valueOf(results.getOpinion().getSections().get(0).get("body"));
        assertTrue(body.contains("不确定性"));
        assertFalse(body.contains("必然胜诉"));
        assertTrue(results.getOpinion().getSections().stream()
                .anyMatch(s -> String.valueOf(s.get("body")).contains("AI辅助")));
        assertTrue(Boolean.TRUE.equals(guard.getPassed()));
        assertEquals("PASSED_WITH_WARNINGS", guard.getStatus());
        CaseGuardIssue abs = guard.getIssueItems().stream()
                .filter(i -> "ABSOLUTE_WORDING".equals(i.getCode()))
                .findFirst()
                .orElseThrow();
        assertEquals("WARN", abs.getSeverity());
    }
}
