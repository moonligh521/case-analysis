package com.moonligh.caseanalysis.service.caseanalysis.dispute;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.moonligh.caseanalysis.domain.caseanalysis.ledger.AnalysisElement;
import com.moonligh.caseanalysis.domain.caseanalysis.ledger.AnalysisIssue;
import com.moonligh.caseanalysis.domain.caseanalysis.ledger.Importance;
import com.moonligh.caseanalysis.domain.caseanalysis.ledger.SupportStatus;
import java.util.List;
import org.junit.jupiter.api.Test;

class IssueCandidateLibraryTest {

    private final IssueCandidateLibrary library = new IssueCandidateLibrary();

    @Test
    void paymentTriggerDependsOnAcceptanceAndObligation() {
        List<AnalysisIssue> issues = library.activate(List.of(
                element("obligation", "CONTRACT", "PRIMARY_OBLIGATION", SupportStatus.SUPPORTED, Importance.CRITICAL),
                element("acceptance", "CONTRACT", "INSPECTION_ACCEPTANCE", SupportStatus.CONTESTED, Importance.CRITICAL),
                element("trigger", "CONTRACT", "OBLIGATION_TRIGGER", SupportStatus.UNKNOWN, Importance.CRITICAL)),
                "session-1", "4");

        AnalysisIssue trigger = byElement(issues, "trigger");
        assertTrue(trigger.getDependsOnIssueIds().contains(byElement(issues, "obligation").getIssueId()));
        assertTrue(trigger.getDependsOnIssueIds().contains(byElement(issues, "acceptance").getIssueId()));
    }

    @Test
    void tortCausationDependsOnConductDamageAndResponsibleParty() {
        List<AnalysisIssue> issues = library.activate(List.of(
                element("conduct", "TORT", "TORT_ACT", SupportStatus.CONTESTED, Importance.CRITICAL),
                element("damage", "TORT", "DAMAGE", SupportStatus.PARTIALLY_SUPPORTED, Importance.CRITICAL),
                element("party", "TORT", "RESPONSIBLE_PARTY", SupportStatus.UNKNOWN, Importance.CRITICAL),
                element("cause", "TORT", "CAUSATION", SupportStatus.UNKNOWN, Importance.CRITICAL)),
                "session-1", "4");

        AnalysisIssue causation = byElement(issues, "cause");
        assertEquals(3, causation.getDependsOnIssueIds().size());
    }

    @Test
    void fullySupportedUncontestedElementDoesNotMechanicallyBecomeCoreIssue() {
        AnalysisElement supported = element(
                "formation", "CONTRACT", "FORMATION", SupportStatus.SUPPORTED, Importance.CRITICAL);

        List<AnalysisIssue> issues = library.activate(List.of(supported), "session-1", "4");

        assertFalse(issues.stream().anyMatch(i -> i.getRole() == AnalysisIssue.Role.CORE));
    }

    @Test
    void enhancementPacksAttachToCoreContractAndTortChains() {
        List<AnalysisIssue> issues = library.activate(List.of(
                element("relation", "CONTRACT", "CONTRACT_RELATION", SupportStatus.SUPPORTED, Importance.HIGH),
                element("primary", "CONTRACT", "PRIMARY_OBLIGATION", SupportStatus.SUPPORTED, Importance.HIGH),
                element("sale-subject", "CONTRACT", "SALE_SUBJECT", SupportStatus.UNKNOWN, Importance.HIGH),
                element("delivery", "CONTRACT", "GOODS_DELIVERY", SupportStatus.UNKNOWN, Importance.CRITICAL),
                element("service-scope", "CONTRACT", "SERVICE_SCOPE", SupportStatus.UNKNOWN, Importance.CRITICAL),
                element("service-performance", "CONTRACT", "SERVICE_PERFORMANCE", SupportStatus.UNKNOWN, Importance.CRITICAL),
                element("act", "TORT", "TORT_ACT", SupportStatus.SUPPORTED, Importance.CRITICAL),
                element("injury", "TORT", "INJURY_FACT", SupportStatus.UNKNOWN, Importance.CRITICAL),
                element("diagnosis", "TORT", "DIAGNOSIS_TREATMENT", SupportStatus.UNKNOWN, Importance.HIGH),
                element("responsible", "TORT", "RESPONSIBLE_PARTY", SupportStatus.SUPPORTED, Importance.CRITICAL),
                element("management", "TORT", "MANAGEMENT_DUTY", SupportStatus.UNKNOWN, Importance.CRITICAL),
                element("danger", "TORT", "DANGEROUS_CONDITION", SupportStatus.UNKNOWN, Importance.CRITICAL),
                element("warning", "TORT", "WARNING_PROTECTION", SupportStatus.UNKNOWN, Importance.HIGH)),
                "s", "1");

        assertDepends(issues, "delivery", "sale-subject", "primary");
        assertDepends(issues, "service-performance", "service-scope");
        assertDepends(issues, "diagnosis", "injury");
        assertDepends(issues, "warning", "management", "danger");
    }

    @Test
    void tortDamageAndCompensationFollowFullDeterministicOrder() {
        List<AnalysisIssue> issues = library.activate(List.of(
                element("interest", "TORT", "PROTECTED_INTEREST", SupportStatus.SUPPORTED, Importance.CRITICAL),
                element("act", "TORT", "TORT_ACT", SupportStatus.SUPPORTED, Importance.CRITICAL),
                element("responsible", "TORT", "RESPONSIBLE_PARTY", SupportStatus.SUPPORTED, Importance.CRITICAL),
                element("damage", "TORT", "DAMAGE", SupportStatus.UNKNOWN, Importance.CRITICAL),
                element("causation", "TORT", "CAUSATION", SupportStatus.UNKNOWN, Importance.CRITICAL),
                element("loss", "TORT", "LOSS_ITEMS", SupportStatus.UNKNOWN, Importance.HIGH),
                element("scope", "TORT", "COMPENSATION_SCOPE", SupportStatus.UNKNOWN, Importance.HIGH)),
                "s", "1");

        assertDepends(issues, "damage", "act");
        assertDepends(issues, "causation", "act", "damage", "responsible");
        assertDepends(issues, "loss", "damage", "causation");
        assertDepends(issues, "scope", "loss", "causation");
    }

    private static void assertDepends(List<AnalysisIssue> issues, String target, String... dependencies) {
        AnalysisIssue issue = byElement(issues, target);
        for (String dependency : dependencies) {
            assertTrue(issue.getDependsOnIssueIds().contains(byElement(issues, dependency).getIssueId()),
                    target + " should depend on " + dependency);
        }
    }

    private static AnalysisIssue byElement(List<AnalysisIssue> issues, String elementId) {
        return issues.stream().filter(i -> i.getElementIds().contains(elementId)).findFirst().orElseThrow();
    }

    private static AnalysisElement element(
            String id, String domain, String code, SupportStatus status, Importance importance) {
        AnalysisElement element = new AnalysisElement();
        element.setElementId(id);
        element.setDomain(domain);
        element.setElementCode(code);
        element.setName(code);
        element.setSupportStatus(status);
        element.setImportance(importance);
        element.setSupportingFactIds(status == SupportStatus.SUPPORTED ? List.of("fact-" + id) : List.of());
        element.setContestedFactIds(status == SupportStatus.CONTESTED ? List.of("fact-" + id) : List.of());
        return element;
    }
}
