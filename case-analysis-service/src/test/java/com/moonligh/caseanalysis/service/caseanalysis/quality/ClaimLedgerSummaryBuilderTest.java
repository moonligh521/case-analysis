package com.moonligh.caseanalysis.service.caseanalysis.quality;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.moonligh.caseanalysis.domain.caseanalysis.model.CaseOrganizeSnapshot;
import com.moonligh.caseanalysis.domain.caseanalysis.model.ClaimItem;
import com.moonligh.caseanalysis.domain.caseanalysis.model.ContractPaymentPhase;
import com.moonligh.caseanalysis.infra.caseanalysis.CaseAnalysisSessionDocument;
import java.math.BigDecimal;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

class ClaimLedgerSummaryBuilderTest {

    @Test
    void buildsServerSummaryWithoutPromotingUnprovenPhases() {
        CaseOrganizeSnapshot org = new CaseOrganizeSnapshot();
        ContractPaymentPhase phase = new ContractPaymentPhase();
        phase.setPhase("3.1");
        phase.setAmount("1000");
        phase.setConditionStatus("UNPROVEN");
        phase.setConditions("项目方付款后支付");
        org.setPaymentPhases(List.of(phase));

        ClaimItem claim = new ClaimItem();
        claim.setClaimId("claim-1");
        claim.setType("PRINCIPAL");
        claim.setAssertedAmount(new BigDecimal("1016962.10"));
        claim.setStatus("USER_ASSERTED");
        claim.syncAmountAliases();

        CaseAnalysisSessionDocument doc = new CaseAnalysisSessionDocument();
        doc.setOrganize(org);
        doc.setClaimLedger(List.of(claim));

        Map<String, Object> summary = new ClaimLedgerSummaryBuilder().build(doc);
        @SuppressWarnings("unchecked")
        List<Map<String, Object>> claims = (List<Map<String, Object>>) summary.get("claims");
        @SuppressWarnings("unchecked")
        List<Map<String, Object>> phases = (List<Map<String, Object>>) summary.get("paymentPhases");
        assertEquals(new BigDecimal("1016962.10"), claims.get(0).get("assertedAmount"));
        assertNull(claims.get(0).get("provenDueAmount"));
        assertEquals("ASSERTION_ONLY", phases.get(0).get("displayMode"));
        assertNull(phases.get(0).get("provenDueAmount"));
        assertTrue(ClaimLedgerSummaryBuilder.isDueLanguageBlocked("应支付货款", "UNPROVEN"));
        assertFalse(ClaimLedgerSummaryBuilder.isDueLanguageBlocked("应支付货款", "PROVEN"));
    }
}
