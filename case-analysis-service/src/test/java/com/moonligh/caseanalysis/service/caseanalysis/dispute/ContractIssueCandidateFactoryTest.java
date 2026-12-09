package com.moonligh.caseanalysis.service.caseanalysis.dispute;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.moonligh.caseanalysis.domain.caseanalysis.model.CaseDisputeItem;
import com.moonligh.caseanalysis.domain.caseanalysis.model.CaseOrganizeSnapshot;
import com.moonligh.caseanalysis.domain.caseanalysis.model.ContractPaymentPhase;
import com.moonligh.caseanalysis.domain.caseanalysis.model.FactBullet;
import com.moonligh.caseanalysis.domain.caseanalysis.model.NormalizedOrganize;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

class ContractIssueCandidateFactoryTest {

    private final ContractIssueCandidateFactory factory = new ContractIssueCandidateFactory();

    @Test
    void buildCarriesFactIdsAndDomainCode() {
        IssueCandidate candidate = factory.build(
                "PAYMENT_DUE",
                List.of("F01", "F02"),
                List.of("3.1"),
                20,
                List.of("ACCEPTANCE"));
        assertEquals("PAYMENT_DUE", candidate.issueCode());
        assertEquals(List.of("F01", "F02"), candidate.factIds());
        assertEquals(List.of("3.1"), candidate.paymentPhaseNos());
        assertEquals(20, candidate.priority());
    }

    @Test
    void createFromFactsAttachesExistingFactIds() {
        NormalizedOrganize normalized = new NormalizedOrganize();
        FactBullet payment = new FactBullet();
        payment.setId("F01");
        payment.setText("合同约定分期付款条件");
        FactBullet delivery = new FactBullet();
        delivery.setId("F02");
        delivery.setText("货物交付与验收记录");
        normalized.setFactBullets(List.of(payment, delivery));

        CaseOrganizeSnapshot organize = new CaseOrganizeSnapshot();
        organize.setPlaintiffs(List.of("甲公司"));
        organize.setDefendants(List.of("乙公司"));
        ContractPaymentPhase phase = new ContractPaymentPhase();
        phase.setPhase("1");
        phase.setEvidenceFactIds(List.of("F01"));
        organize.setPaymentPhases(List.of(phase));

        List<IssueCandidate> candidates = factory.create(normalized, organize);
        assertFalse(candidates.isEmpty());
        assertTrue(candidates.stream().anyMatch(c -> "PAYMENT_DUE".equals(c.issueCode())));
        IssueCandidate paymentDue = candidates.stream()
                .filter(c -> "PAYMENT_DUE".equals(c.issueCode()))
                .findFirst()
                .orElseThrow();
        assertTrue(paymentDue.factIds().contains("F01"));

        List<CaseDisputeItem> items = factory.toDisputeItems(List.of(paymentDue));
        assertEquals(1, items.size());
        assertEquals(List.of("F01"), items.get(0).getFactIds());
        assertEquals("PAYMENT_DUE", items.get(0).getIssueCode());
    }

    @Test
    void mergeModelWordingRejectsInventedFactIds() {
        IssueCandidate factoryCandidate = factory.build(
                "QUALITY_OBJECTION", List.of("F03"), List.of(), 40, List.of());
        CaseDisputeItem model = new CaseDisputeItem();
        model.setIssueCode("QUALITY_OBJECTION");
        model.setTitle("质量异议是否成立");
        model.setFactIds(new ArrayList<>(List.of("F03", "INVENTED-999")));

        List<CaseDisputeItem> merged =
                factory.mergeModelWording(List.of(factoryCandidate), List.of(model));
        assertEquals(1, merged.size());
        assertEquals("质量异议是否成立", merged.get(0).getTitle());
        assertTrue(merged.get(0).getFactIds().contains("F03"));
        assertFalse(merged.get(0).getFactIds().contains("INVENTED-999"));
    }
}
