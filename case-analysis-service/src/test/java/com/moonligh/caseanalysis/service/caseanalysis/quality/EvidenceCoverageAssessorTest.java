package com.moonligh.caseanalysis.service.caseanalysis.quality;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.moonligh.caseanalysis.domain.caseanalysis.model.CaseSyncSnapshot;
import java.util.List;
import org.junit.jupiter.api.Test;

class EvidenceCoverageAssessorTest {

    private final P03EvidenceLedgerCompiler compiler = new P03EvidenceLedgerCompiler(
            new ObjectMapper(),
            new ContractScenarioRouter(),
            List.of(
                    new AcceptanceEvidenceExtractor(),
                    new WarrantyEvidenceExtractor(),
                    new GenericContractEvidenceExtractor()));

    @Test
    void contractConditionDoesNotCoverActualUpstreamReceipt() {
        CaseSyncSnapshot sync = PaymentPhaseLedgerTest.pageFactsSync();
        List<EvidenceFact> facts = compiler.compile(sync).confirmedFacts();
        assertTrue(EvidenceCoverageAssessor.assessUpstreamReceipt(sync, facts)
                != EvidenceSufficiency.PRESENT);
    }

    @Test
    void bankAccountDoesNotCoverDefendantPaymentFlow() {
        CaseSyncSnapshot sync = PaymentPhaseLedgerTest.pageFactsSync();
        List<EvidenceFact> facts = List.of(new EvidenceFact(
                "CONTRACT",
                "乙方账户信息：开户行招商银行 银行账号5120202",
                "采购合同.pdf",
                "x",
                3,
                "CONFIRMED"));
        assertTrue(EvidenceCoverageAssessor.assessDefendantPaymentFlow(sync, facts)
                != EvidenceSufficiency.PRESENT);
    }

    @Test
    void invoiceObligationDoesNotCoverInvoiceAndDeliveryProof() {
        CaseSyncSnapshot sync = PaymentPhaseLedgerTest.pageFactsSync();
        assertTrue(EvidenceCoverageAssessor.assessInvoiceDelivery(sync, List.of())
                != EvidenceSufficiency.PRESENT);
    }

    @Test
    void ledgerInvoiceTypeWithoutNumberDoesNotCoverInvoiceDelivery() {
        List<EvidenceFact> facts = List.of(new EvidenceFact(
                "INVOICE",
                "项目方支付30%且乙方开票后7个工作日",
                "采购合同.pdf",
                "x",
                3,
                "CONFIRMED"));
        assertTrue(EvidenceCoverageAssessor.assessInvoiceDelivery(null, facts)
                != EvidenceSufficiency.PRESENT);
    }

    @Test
    void riskReminderDoesNotCoverRectificationCompletion() {
        List<EvidenceFact> facts = List.of(new EvidenceFact(
                "ACCEPTANCE",
                "验收存在整改/关联待核：资料缺失。需核对整改完成情况。",
                "验收单.pdf",
                "r1",
                1,
                "RISK"));
        assertTrue(EvidenceCoverageAssessor.assessRectificationCompletion(null, facts)
                != EvidenceSufficiency.PRESENT);
    }

    @Test
    void acceptanceRiskAlwaysLeavesFinalAcceptanceAndRectificationPending() {
        CaseSyncSnapshot sync = new CaseSyncSnapshot();
        sync.setSummary("买卖合同纠纷");
        sync.setAttachmentFactPackNames(List.of("验收单.pdf"));
        sync.setAttachmentFactPacks(List.of("""
                {"facts":[{"factId":"acc-1","type":"ACCEPTANCE","pageFrom":2,
                "quote":"资料缺失、培训未进行、需进一步优化整改事项"}]}
                """));
        P03EvidenceLedger ledger = compiler.compile(sync);
        assertTrue(ledger.deterministicPendingChecks().stream().anyMatch(p -> p.contains("终验")));
        assertTrue(ledger.deterministicPendingChecks().stream().anyMatch(p -> p.contains("整改完成")));
        assertTrue(ledger.deterministicPendingChecks().size() >= 5);
    }

    @Test
    void declaredRiskItemsAreNormalizedBeforeFinalRiskFact() {
        assertFalse(AcceptanceEvidenceExtractor.normalizeRectificationItem("部分设备资料缺失 2、")
                .contains("2、"));
        assertTrue(AcceptanceEvidenceExtractor.normalizeRectificationItem("部分设备资料缺失")
                .contains("资料缺失"));
    }
}
