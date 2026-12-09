package com.moonligh.caseanalysis.service.caseanalysis.quality;

import static org.junit.jupiter.api.Assertions.assertEquals;

import com.moonligh.caseanalysis.domain.caseanalysis.model.CaseGuardIssue;
import com.moonligh.caseanalysis.domain.caseanalysis.model.CaseGuardResult;
import com.moonligh.caseanalysis.domain.caseanalysis.model.ResultTabMeta;
import com.moonligh.caseanalysis.service.caseanalysis.CaseAnalysisResultVersionSupport;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.List;
import org.junit.jupiter.api.Test;

class ResultStatusProjectionTest {

    @Test
    void blockedGuardProjectsTabBlockedNotFailed() {
        Map<String, ResultTabMeta> meta = new LinkedHashMap<>();
        for (String key : CaseAnalysisResultVersionSupport.TAB_KEYS) {
            ResultTabMeta tab = new ResultTabMeta();
            tab.setStatus(CaseAnalysisResultVersionSupport.STATUS_COMPLETED);
            meta.put(key, tab);
        }
        CaseGuardResult guard = new CaseGuardResult();
        guard.getIssueItems().add(new CaseGuardIssue(
                "EMPTY_SHELL", "BLOCK", "opinion", "法律意见为空壳", "opinion", "重跑"));
        P11GuardStatus.apply(guard);
        CaseAnalysisResultVersionSupport.applyGuardTabOutcomes(meta, guard);
        assertEquals(CaseAnalysisResultVersionSupport.STATUS_BLOCKED, meta.get("opinion").getStatus());
        assertEquals(CaseAnalysisResultVersionSupport.STATUS_COMPLETED, meta.get("judgment").getStatus());
    }

    @Test
    void technicalFailureUsesFailedTechnical() {
        Map<String, ResultTabMeta> meta = new LinkedHashMap<>();
        ResultTabMeta tab = new ResultTabMeta();
        tab.setStatus(CaseAnalysisResultVersionSupport.STATUS_FAILED_TECHNICAL);
        meta.put("judgment", tab);
        CaseAnalysisResultVersionSupport.projectTabRevisions(meta, "run1", 1);
        assertEquals("FAILED_TECHNICAL", meta.get("judgment").getOutcome());
    }

    @Test
    void incompletePaymentPlanBlocksAllP06ThroughP10Tabs() {
        Map<String, ResultTabMeta> meta = new LinkedHashMap<>();
        for (String key : CaseAnalysisResultVersionSupport.TAB_KEYS) {
            ResultTabMeta tab = new ResultTabMeta();
            tab.setStatus(CaseAnalysisResultVersionSupport.STATUS_COMPLETED);
            meta.put(key, tab);
        }
        CaseGuardResult guard = new CaseGuardResult();
        P11GuardStatus.addBlock(
                guard,
                "P03_PAYMENT_PHASE_INCOMPLETE",
                "organize.paymentPhases",
                "P03",
                "付款计划不完整",
                "重跑 P03 与 P06-P10");

        CaseAnalysisResultVersionSupport.applyGuardTabOutcomes(meta, guard);

        assertEquals(List.of("BLOCKED", "BLOCKED", "BLOCKED", "BLOCKED", "BLOCKED"),
                CaseAnalysisResultVersionSupport.TAB_KEYS.stream().map(key -> meta.get(key).getStatus()).toList());
    }

    @Test
    void partyPendingVerifyMarksEvidenceValidateStatus() {
        Map<String, ResultTabMeta> meta = new LinkedHashMap<>();
        for (String key : CaseAnalysisResultVersionSupport.TAB_KEYS) {
            ResultTabMeta tab = new ResultTabMeta();
            tab.setStatus(CaseAnalysisResultVersionSupport.STATUS_COMPLETED);
            meta.put(key, tab);
        }
        CaseGuardResult guard = new CaseGuardResult();
        guard.getIssueItems().add(new CaseGuardIssue(
                "PARTY_NAME_PENDING_VERIFY", "WARN", "organize.parties", "主体名称待核", "evidence", "核对"));
        guard.setStatus("PASSED_WITH_WARNINGS");
        guard.setPassed(true);

        CaseAnalysisResultVersionSupport.applyGuardTabOutcomes(meta, guard);

        assertEquals(CaseAnalysisResultVersionSupport.STATUS_COMPLETED, meta.get("evidence").getStatus());
        assertEquals("PENDING_VERIFY", meta.get("evidence").getValidateStatus());
        assertEquals(CaseAnalysisResultVersionSupport.STATUS_COMPLETED, meta.get("opinion").getStatus());
    }
}
