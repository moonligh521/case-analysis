package com.moonligh.caseanalysis.service.caseanalysis.quality.p11;

import static org.junit.jupiter.api.Assertions.assertEquals;

import com.moonligh.caseanalysis.domain.caseanalysis.model.CaseGuardIssue;
import com.moonligh.caseanalysis.domain.caseanalysis.model.CaseGuardResult;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

class P11IssueDeduplicatorTest {
    @Test
    void tabFailureAliasesMergeByCanonicalTabTarget() {
        CaseGuardIssue deterministic = issue(
                "P11_TAB_NOT_SUCCESS", "BLOCK", "opinion", List.of("opinion"),
                "STEP4/P08", "DETERMINISTIC");
        CaseGuardIssue legacy = issue(
                "RESULT_TAB_FAILED", "BLOCK", "resultsMeta.opinion.status", List.of(),
                "STEP4/P06-P10", "LEGACY_GATE");
        CaseGuardIssue model = issue(
                "BLOCKED_DEGRADED", "WARN", "tabs.opinion", List.of(),
                "STEP2/P03", "MODEL");
        CaseGuardResult guard = new CaseGuardResult();
        guard.setIssueItems(new ArrayList<>(List.of(legacy, model, deterministic)));

        P11IssueDeduplicator.normalize(guard);

        assertEquals(1, guard.getIssueItems().size());
        assertEquals("P11_TAB_NOT_SUCCESS", guard.getIssueItems().get(0).getCode());
        assertEquals("DETERMINISTIC", guard.getIssueItems().get(0).getSource());
        assertEquals("STEP4/P08", guard.getIssueItems().get(0).getRepairStep());
        assertEquals(1, guard.getIssues().size());
    }

    @Test
    void modelEarlierRepairNeverRewritesDeterministicIssue() {
        CaseGuardIssue deterministic = issue(
                "P11_STALE_RESULT", "BLOCK", "resultRevision", List.of("7", "8"),
                "STEP4/P08", "DETERMINISTIC");
        CaseGuardIssue model = issue(
                "STALE_RESULT", "WARN", "resultRevision", List.of("7", "8"),
                "STEP1/P02", "MODEL");
        CaseGuardResult guard = new CaseGuardResult();
        guard.setIssueItems(new ArrayList<>(List.of(model, deterministic)));

        P11IssueDeduplicator.normalize(guard);

        assertEquals(1, guard.getIssueItems().size());
        assertEquals("STEP4/P08", guard.getIssueItems().get(0).getRepairStep());
    }

    private static CaseGuardIssue issue(
            String code, String severity, String path, List<String> ids, String step, String source) {
        CaseGuardIssue issue = new CaseGuardIssue(code, severity, path, code);
        issue.setRelatedIds(ids);
        issue.setRepairStep(step);
        issue.setSource(source);
        return issue;
    }
}
