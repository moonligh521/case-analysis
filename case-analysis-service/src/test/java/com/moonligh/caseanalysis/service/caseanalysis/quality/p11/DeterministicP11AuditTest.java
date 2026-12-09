package com.moonligh.caseanalysis.service.caseanalysis.quality.p11;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.moonligh.caseanalysis.domain.caseanalysis.model.CaseGuardIssue;
import com.moonligh.caseanalysis.domain.caseanalysis.model.CaseGuardResult;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

class DeterministicP11AuditTest {
    private final DeterministicP11Audit audit = new DeterministicP11Audit();

    @Test
    void deterministicBlockerSurvivesEmptyFailingOrContradictoryModelAudit() {
        var doc = P11TestFixtures.clean("CONTRACT");
        doc.getResultsMeta().get("opinion").setStatus("FAILED");
        for (CaseGuardResult model : List.of(emptyGuard(), warningGuard(), contradictoryPassGuard())) {
            CaseGuardResult merged = audit.apply(P11ValidationContext.from(doc), model);
            assertFalse(Boolean.TRUE.equals(merged.getPassed()));
            CaseGuardIssue issue = merged.getIssueItems().stream()
                    .filter(i -> "P11_TAB_NOT_SUCCESS".equals(i.getCode())).findFirst().orElseThrow();
            assertTrue("BLOCK".equals(issue.getSeverity()));
            assertTrue(issue.getRelatedIds().equals(List.of("opinion")));
            assertTrue("STEP4/P08".equals(issue.getRepairStep()));
        }
    }

    @Test
    void warningOnlyRemainsPublishableAtGuardLevel() {
        CaseGuardResult merged = audit.apply(
                P11ValidationContext.from(P11TestFixtures.clean("CONTRACT")), warningGuard());
        assertTrue(Boolean.TRUE.equals(merged.getPassed()), merged.getIssueItems().toString());
        assertTrue(merged.getIssueItems().stream()
                .filter(i -> "LLM_STYLE".equals(i.getCode()))
                .allMatch(i -> "MODEL".equals(i.getSource())));
    }

    @Test
    void auditDoesNotMutateImmutableProjection() throws Exception {
        var doc = P11TestFixtures.clean("CONTRACT");
        ObjectMapper mapper = new ObjectMapper().findAndRegisterModules();
        String before = mapper.writeValueAsString(doc.getResults());

        audit.apply(P11ValidationContext.from(doc), contradictoryPassGuard());

        assertTrue(before.equals(mapper.writeValueAsString(doc.getResults())));
    }

    @Test
    void modelBlockIsDowngradedAndDuplicateKeepsDeterministicBlocker() {
        var doc = P11TestFixtures.clean("CONTRACT");
        doc.getResultsMeta().get("opinion").setStatus("FAILED");
        CaseGuardResult model = emptyGuard();
        CaseGuardIssue duplicate = new CaseGuardIssue(
                "P11_TAB_NOT_SUCCESS", "BLOCK", "opinion", "模型声称阻断");
        duplicate.setRelatedIds(List.of("opinion"));
        model.getIssueItems().add(duplicate);

        CaseGuardResult merged = audit.apply(P11ValidationContext.from(doc), model);

        assertTrue(merged.getIssueItems().stream()
                .filter(i -> "P11_TAB_NOT_SUCCESS".equals(i.getCode()))
                .count() == 1);
        CaseGuardIssue kept = merged.getIssueItems().stream()
                .filter(i -> "P11_TAB_NOT_SUCCESS".equals(i.getCode())).findFirst().orElseThrow();
        assertTrue("BLOCK".equals(kept.getSeverity()));
        assertTrue("DETERMINISTIC".equals(kept.getSource()));
    }

    private static CaseGuardResult emptyGuard() {
        CaseGuardResult guard = new CaseGuardResult();
        guard.setIssueItems(new ArrayList<>());
        guard.setIssues(new ArrayList<>());
        return guard;
    }

    private static CaseGuardResult warningGuard() {
        CaseGuardResult guard = emptyGuard();
        guard.getIssueItems().add(new CaseGuardIssue("LLM_STYLE", "WARN", "opinion", "措辞可改善"));
        return guard;
    }

    private static CaseGuardResult contradictoryPassGuard() {
        CaseGuardResult guard = emptyGuard();
        guard.setPassed(true);
        guard.setStatus("PASSED");
        return guard;
    }
}
