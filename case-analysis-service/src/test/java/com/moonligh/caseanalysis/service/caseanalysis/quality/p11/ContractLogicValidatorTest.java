package com.moonligh.caseanalysis.service.caseanalysis.quality.p11;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.moonligh.caseanalysis.domain.caseanalysis.ledger.IssueConclusion;
import com.moonligh.caseanalysis.domain.caseanalysis.ledger.SupportStatus;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

class ContractLogicValidatorTest {
    private final ContractLogicValidator validator = new ContractLogicValidator();

    @Test
    void cleanContractPasses() {
        var doc = P11TestFixtures.clean("CONTRACT");
        assertEquals("当前争点法律意见（IssueConclusion 只读投影，含待核边界）", doc.getResults().getOpinion().getTitle());
        var issues = validator.validate(P11ValidationContext.from(doc));
        assertTrue(issues.stream().noneMatch(i -> i.severity() == P11IssueSeverity.BLOCKER), issues.toString());
    }

    @Test
    void debtArithmeticMismatchBlocks() {
        var doc = P11TestFixtures.clean("CONTRACT");
        var claim = new com.moonligh.caseanalysis.domain.caseanalysis.model.ClaimItem();
        claim.setClaimId("principal-1");
        claim.setType("PRINCIPAL");
        claim.setCalculation("100-30=80");
        claim.setProvenDueAmount(new java.math.BigDecimal("70"));
        claim.setEvidenceIds(List.of("ev-support"));
        doc.setClaimLedger(List.of(claim));
        assertCode(doc, "CONTRACT_DEBT_ARITHMETIC_MISMATCH", List.of("principal-1"));
    }

    @Test
    void unsupportedPaymentConditionCannotBecomeDue() {
        var doc = P11TestFixtures.clean("CONTRACT");
        doc.getOrganize().getElements().add(
                P11TestFixtures.element("condition", "CONTRACT", "OBLIGATION_TRIGGER", SupportStatus.UNSUPPORTED));
        doc.getAnalysisIssues().get(0).setElementIds(List.of("condition"));
        doc.getIssueConclusions().get(0).setSupportingElementIds(List.of("condition"));
        doc.getResults().getOpinion().getSections().get(0).put("conclusion", "付款条件已成就，应当支付");
        assertCode(doc, "CONTRACT_PAYMENT_DUE_UNSUPPORTED_CONDITION", List.of("condition"));
    }

    @Test
    void receiptAloneCannotEstablishAcceptance() {
        var doc = P11TestFixtures.clean("CONTRACT");
        var receipt = P11TestFixtures.caseFact("receipt", "DELIVERY", "货物已签收");
        doc.getOrganize().getCaseFacts().add(receipt);
        var acceptance = P11TestFixtures.element(
                "acceptance", "CONTRACT", "INSPECTION_ACCEPTANCE", SupportStatus.SUPPORTED);
        acceptance.setSupportingFactIds(List.of("receipt"));
        doc.getOrganize().getElements().add(acceptance);
        assertCode(doc, "CONTRACT_RECEIPT_AS_ACCEPTANCE", List.of("acceptance", "receipt"));
    }

    @Test
    void acceptanceAloneCannotEstablishPaymentDue() {
        var doc = P11TestFixtures.clean("CONTRACT");
        doc.getOrganize().getCaseFacts().add(P11TestFixtures.caseFact(
                "acceptance-fact", "ACCEPTANCE", "验收完成"));
        var due = P11TestFixtures.element(
                "due", "CONTRACT", "OBLIGATION_TRIGGER", SupportStatus.SUPPORTED);
        due.setSupportingFactIds(List.of("acceptance-fact"));
        doc.getOrganize().getElements().add(due);
        assertCode(doc, "CONTRACT_ACCEPTANCE_AS_PAYMENT_DUE", List.of("due", "acceptance-fact"));
    }

    @Test
    void unsupportedBreachLossOrCausationCannotBecomeCertain() {
        for (String code : List.of("BREACH", "LOSS", "CONTRACT_CAUSATION")) {
            var doc = P11TestFixtures.clean("CONTRACT");
            var unsupported = P11TestFixtures.element("unsupported-" + code, "CONTRACT", code, SupportStatus.UNSUPPORTED);
            doc.getOrganize().getElements().add(unsupported);
            doc.getAnalysisIssues().get(0).setElementIds(List.of(unsupported.getElementId()));
            doc.getIssueConclusions().get(0).setSupportingElementIds(List.of(unsupported.getElementId()));
            assertCode(doc, "CONTRACT_CERTAINTY_WITH_UNSUPPORTED_ELEMENT", List.of("issue-1", unsupported.getElementId()));
        }
    }

    @Test
    void conditionalP05CannotBecomeCertainDownstream() {
        var doc = P11TestFixtures.clean("CONTRACT");
        doc.getIssueConclusions().get(0).setConclusionType(IssueConclusion.ConclusionType.CONDITIONAL);
        assertCode(doc, "CONTRACT_DOWNSTREAM_CERTAINTY_FROM_CONDITIONAL", List.of("issue-1"));
    }

    @Test
    void paymentTextOnAnotherIssueDoesNotBindUnsupportedTrigger() {
        var doc = P11TestFixtures.clean("CONTRACT");
        var trigger = P11TestFixtures.element(
                "trigger-other", "CONTRACT", "OBLIGATION_TRIGGER", SupportStatus.UNSUPPORTED);
        doc.getOrganize().getElements().add(trigger);
        var other = new com.moonligh.caseanalysis.domain.caseanalysis.ledger.AnalysisIssue();
        other.setIssueId("issue-other");
        other.setElementIds(List.of("trigger-other"));
        doc.setAnalysisIssues(new java.util.ArrayList<>(doc.getAnalysisIssues()));
        doc.getAnalysisIssues().add(other);
        doc.getResults().getOpinion().getSections().get(0).put("conclusion", "付款条件已成就，应当支付");

        var issues = validator.validate(P11ValidationContext.from(doc));

        assertTrue(issues.stream().noneMatch(i ->
                "CONTRACT_PAYMENT_DUE_UNSUPPORTED_CONDITION".equals(i.code())
                        && i.relatedIds().contains("trigger-other")));
    }

    @Test
    void nestedConditionsAndArrayNextActionsAreValidated() {
        var doc = P11TestFixtures.clean("CONTRACT");
        var condition = P11TestFixtures.element(
                "condition", "CONTRACT", "OBLIGATION_TRIGGER", SupportStatus.UNSUPPORTED);
        doc.getOrganize().getElements().add(condition);
        doc.getAnalysisIssues().get(0).setElementIds(List.of("condition"));
        var row = doc.getResults().getOpinion().getSections().get(0);
        row.put("conclusion", "需继续核验");
        row.put("conditions", List.of(Map.of("text", "付款条件已成就")));
        row.put("nextActions", new Object[] {"应当支付"});

        assertCode(doc, "CONTRACT_PAYMENT_DUE_UNSUPPORTED_CONDITION", List.of("condition"));
    }

    @Test
    void quotedPartyPaymentDemandDoesNotTriggerPaymentCertaintyBlock() {
        var doc = P11TestFixtures.clean("CONTRACT");
        var condition = P11TestFixtures.element(
                "condition", "CONTRACT", "OBLIGATION_TRIGGER", SupportStatus.UNSUPPORTED);
        doc.getOrganize().getElements().add(condition);
        doc.getAnalysisIssues().get(0).setElementIds(List.of("condition"));
        var row = doc.getResults().getOpinion().getSections().get(0);
        row.put("conclusion", "付款条件仍待核验");
        row.put("partyArguments", Map.of(
                "claimant", "原告主张付款条件已成就，应当支付",
                "respondent", "被告引述赔偿20万元"));

        var issues = validator.validate(P11ValidationContext.from(doc));

        assertTrue(issues.stream().noneMatch(i ->
                "CONTRACT_PAYMENT_DUE_UNSUPPORTED_CONDITION".equals(i.code())), issues.toString());
    }

    private void assertCode(
            com.moonligh.caseanalysis.infra.caseanalysis.CaseAnalysisSessionDocument doc,
            String code,
            List<String> relatedIds) {
        P11QualityIssue issue = validator.validate(P11ValidationContext.from(doc)).stream()
                .filter(i -> code.equals(i.code())).findFirst().orElseThrow();
        assertEquals(P11IssueSeverity.BLOCKER, issue.severity());
        assertEquals(relatedIds, issue.relatedIds());
        String expected = switch (code) {
            case "CONTRACT_DOWNSTREAM_CERTAINTY_FROM_CONDITIONAL" -> "STEP4/P06-P10";
            case "CONTRACT_CERTAINTY_WITH_UNSUPPORTED_ELEMENT" -> "STEP2/P03";
            default -> "STEP2/P03";
        };
        assertEquals(expected, issue.repairStep());
    }
}
