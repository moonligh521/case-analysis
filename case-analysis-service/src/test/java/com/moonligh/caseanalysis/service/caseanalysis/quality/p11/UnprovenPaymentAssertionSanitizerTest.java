package com.moonligh.caseanalysis.service.caseanalysis.quality.p11;

import static org.junit.jupiter.api.Assertions.assertTrue;

import com.moonligh.caseanalysis.domain.caseanalysis.ledger.SupportStatus;
import com.moonligh.caseanalysis.domain.caseanalysis.model.CaseAnalysisResults;
import com.moonligh.caseanalysis.domain.caseanalysis.model.CaseOrganizeSnapshot;
import com.moonligh.caseanalysis.domain.caseanalysis.model.ContractPaymentPhase;
import com.moonligh.caseanalysis.service.caseanalysis.quality.UnprovenPaymentAssertionSanitizer;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

class UnprovenPaymentAssertionSanitizerTest {

    @Test
    void unprovenPhasesLoseDueLanguageBeforeP11() {
        var doc = P11TestFixtures.clean("CONTRACT");
        ContractPaymentPhase phase = new ContractPaymentPhase();
        phase.setPhase("3.1");
        phase.setConditionStatus("UNPROVEN");
        doc.getOrganize().setPaymentPhases(List.of(phase));
        doc.getOrganize().getElements().add(
                P11TestFixtures.element("condition", "CONTRACT", "OBLIGATION_TRIGGER", SupportStatus.UNSUPPORTED));
        doc.getAnalysisIssues().get(0).setElementIds(List.of("condition"));
        var row = doc.getResults().getOpinion().getSections().get(0);
        row.put("conclusion", "付款条件已成就，应当支付");
        row.put("nextActions", new ArrayList<>(List.of("应支付货款")));

        new UnprovenPaymentAssertionSanitizer().sanitize(doc.getResults(), doc.getOrganize());

        String text = String.valueOf(row);
        assertTrue(!text.contains("应当支付") && !text.contains("应支付") && !text.contains("付款条件已成就"),
                text);
        var issues = new ContractLogicValidator().validate(P11ValidationContext.from(doc));
        assertTrue(issues.stream().noneMatch(i ->
                "CONTRACT_PAYMENT_DUE_UNSUPPORTED_CONDITION".equals(i.code())), issues.toString());
    }

    @Test
    void quotedPartyDemandIsLeftAlone() {
        CaseOrganizeSnapshot organize = new CaseOrganizeSnapshot();
        ContractPaymentPhase phase = new ContractPaymentPhase();
        phase.setPhase("3.1");
        phase.setConditionStatus("UNPROVEN");
        organize.setPaymentPhases(List.of(phase));
        CaseAnalysisResults results = new CaseAnalysisResults();
        java.util.LinkedHashMap<String, Object> section = new java.util.LinkedHashMap<>();
        section.put("conclusion", "付款条件仍待核验");
        section.put("partyArguments", new java.util.LinkedHashMap<>(Map.of("claimant", "原告主张应当支付")));
        results.getOpinion().setSections(new ArrayList<>(List.of(section)));

        new UnprovenPaymentAssertionSanitizer().sanitize(results, organize);

        @SuppressWarnings("unchecked")
        Map<String, String> args = (Map<String, String>) results.getOpinion().getSections().get(0).get("partyArguments");
        assertTrue(args.get("claimant").contains("应当支付"));
    }
}
