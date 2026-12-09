package com.moonligh.caseanalysis.service.caseanalysis.quality;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.moonligh.caseanalysis.domain.caseanalysis.model.CaseSyncSnapshot;
import com.moonligh.caseanalysis.service.caseanalysis.quality.PaymentPhaseLedgerTest;
import java.nio.charset.StandardCharsets;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.core.io.ClassPathResource;

class P03EvidenceLedgerCompilerTest {

    private final P03EvidenceLedgerCompiler compiler = new P03EvidenceLedgerCompiler(
            new ObjectMapper(),
            new ContractScenarioRouter(),
            List.of(
                    new AcceptanceEvidenceExtractor(),
                    new WarrantyEvidenceExtractor(),
                    new GenericContractEvidenceExtractor()));

    @Test
    void compilesFourPaymentPhasesFromConfirmedPack() {
        P03EvidenceLedger ledger = compiler.compile(PaymentPhaseLedgerTest.pageFactsSync());
        assertEquals(4, ledger.paymentPhases().size());
        assertEquals("3.1", ledger.paymentPhases().get(0).getPhase());
        assertTrue(ledger.paymentPhases().get(0).getEvidenceFactIds().contains("fact-31"));
    }

    @Test
    void acceptanceRiskWhenRectificationKeywordsPresent() {
        CaseSyncSnapshot sync = new CaseSyncSnapshot();
        sync.setSummary("买卖合同纠纷");
        sync.setAttachmentFactPackNames(List.of("验收单.pdf"));
        sync.setAttachmentFactPacks(List.of("""
                {"facts":[{"factId":"acc-1","type":"ACCEPTANCE","pageFrom":2,
                "quote":"资料缺失、培训未进行、需进一步优化整改事项"}]}
                """));
        P03EvidenceLedger ledger = compiler.compile(sync);
        assertTrue(ledger.confirmedFacts().stream()
                .anyMatch(f -> "RISK".equals(f.status()) && f.text().contains("验收存在整改/关联待核")));
        assertTrue(ledger.confirmedFacts().stream()
                .filter(f -> "RISK".equals(f.status()))
                .allMatch(f -> f.text().contains("不能单独证明")));
    }

    @Test
    void evidenceHashStableForSameInput() {
        CaseSyncSnapshot sync = PaymentPhaseLedgerTest.pageFactsSync();
        String h1 = compiler.compile(sync).evidenceHash();
        String h2 = compiler.compile(sync).evidenceHash();
        assertEquals(h1, h2);
    }

    @Test
    void evidenceHashChangesWhenAttachmentRemoved() {
        CaseSyncSnapshot sync = PaymentPhaseLedgerTest.pageFactsSync();
        String before = compiler.compile(sync).evidenceHash();
        sync.setAttachmentFactPacks(List.of());
        sync.setAttachmentDigest(List.of());
        String after = compiler.compile(sync).evidenceHash();
        assertFalse(before.equals(after));
    }

    @Test
    void fixedPendingChecksWhenNoPaymentProof() {
        P03EvidenceLedger ledger = compiler.compile(PaymentPhaseLedgerTest.pageFactsSync());
        assertTrue(ledger.deterministicPendingCheckItems().stream()
                .anyMatch(p -> PendingCheckIds.PROJECT_PAYMENT_97.equals(p.getCheckId())));
        assertTrue(ledger.deterministicPendingCheckItems().stream()
                .anyMatch(p -> PendingCheckIds.INVOICE_AND_DELIVERY.equals(p.getCheckId())));
    }

    @Test
    void splitRectificationFactsBecomeAcceptanceRisk() throws Exception {
        P03EvidenceLedger ledger = compiler.compile(loadAcceptanceSync());
        assertTrue(ledger.confirmedFacts().stream()
                .anyMatch(f -> "ACCEPTANCE".equals(f.type()) && "RISK".equals(f.status())));
        assertTrue(ledger.confirmedFacts().stream()
                .anyMatch(f -> f.text().contains("部分设备资料缺失")));
    }

    @Test
    void rectificationRiskMentionsRelationAndNoFinalAcceptanceInference() throws Exception {
        P03EvidenceLedger ledger = compiler.compile(loadAcceptanceSync());
        EvidenceFact risk = ledger.confirmedFacts().stream()
                .filter(f -> "RISK".equals(f.status()))
                .findFirst()
                .orElseThrow();
        assertTrue(risk.text().contains("关联待核"));
        assertTrue(risk.text().contains("不能单独证明本合同终验合格"));
        assertTrue(risk.text().contains("关联项目/总包验收") || risk.text().contains("验收材料"));
    }

    @Test
    void attachmentChromeIsNotLedgerFact() throws Exception {
        CaseSyncSnapshot sync = loadAcceptanceSync();
        sync.setAttachmentFactPacks(new java.util.ArrayList<>(List.of("""
                {"facts":[{"factId":"h1","type":"HEADER","pageFrom":1,
                "quote":"【附件：验收单.pdf｜第 11/25 页】"}]}
                """)));
        P03EvidenceLedger ledger = compiler.compile(sync);
        assertFalse(ledger.confirmedFacts().stream()
                .anyMatch(f -> f.text().contains("【附件：") && !f.text().contains("资料缺失")));
    }

    @Test
    void rectificationFactIsNotGenericConfirmedFact() throws Exception {
        P03EvidenceLedger ledger = compiler.compile(loadAcceptanceSync());
        assertFalse(ledger.confirmedFacts().stream()
                .anyMatch(f -> "CONFIRMED".equals(f.status()) && f.text().contains("资料缺失")));
        assertFalse(ledger.confirmedFacts().stream()
                .anyMatch(f -> "CONFIRMED".equals(f.status()) && f.text().contains("培训未进行")));
    }

    @Test
    void perMaterialRiskGuardTriggersWhenOnePackMissesRisk() {
        String packA = """
                {"facts":[{"factId":"a-r1","type":"OTHER","pageFrom":1,"quote":"部分设备资料缺失"}]}
                """;
        String packB = """
                {"facts":[{"factId":"b-r1","type":"OTHER","pageFrom":1,"quote":"安装培训未进行，待整改"}]}
                """;
        CaseSyncSnapshot sync = new CaseSyncSnapshot();
        sync.setSummary("买卖合同纠纷");
        sync.setAttachmentFactPackNames(List.of("验收单A.pdf", "验收单B.pdf"));
        sync.setAttachmentFactPacks(List.of(packA, packB));

        assertTrue(P03EvidenceLedgerCompiler.hasAcceptanceRiskForMaterial(
                List.of(new EvidenceFact("ACCEPTANCE", "risk", "验收单A.pdf", "a", 1, "RISK")),
                "验收单A.pdf"));
        assertFalse(P03EvidenceLedgerCompiler.hasAcceptanceRiskForMaterial(
                List.of(new EvidenceFact("ACCEPTANCE", "risk", "验收单A.pdf", "a", 1, "RISK")),
                "验收单B.pdf"));

        P03EvidenceLedgerCompiler partialCompiler = new P03EvidenceLedgerCompiler(
                new ObjectMapper(),
                new ContractScenarioRouter(),
                List.of(new PartialRiskExtractor(), new GenericContractEvidenceExtractor()));
        P03EvidenceLedger ledger = partialCompiler.compile(sync);

        assertTrue(P03EvidenceLedgerCompiler.hasAcceptanceRiskForMaterial(ledger.confirmedFacts(), "验收单A.pdf"));
        assertFalse(P03EvidenceLedgerCompiler.hasAcceptanceRiskForMaterial(ledger.confirmedFacts(), "验收单B.pdf"));
        assertTrue(ledger.deterministicPendingChecks().stream().anyMatch(p -> p.contains("整改事项")));
    }

    /** 模拟材料 B 整改风险抽取失败的场景，验证 per-pack 守卫仍会补待核项。 */
    static final class PartialRiskExtractor extends AcceptanceEvidenceExtractor {
        @Override
        public List<EvidenceFact> extract(CaseSyncSnapshot sync) {
            return super.extract(sync).stream()
                    .filter(f -> !"验收单B.pdf".equals(f.materialName()) || !"RISK".equals(f.status()))
                    .toList();
        }
    }

    @Test
    void riskMaterialStillKeepsNonRiskAcceptanceFacts() {
        CaseSyncSnapshot sync = new CaseSyncSnapshot();
        sync.setSummary("买卖合同纠纷");
        sync.setAttachmentFactPackNames(List.of("验收单.pdf"));
        sync.setAttachmentFactPacks(List.of("""
                {"facts":[
                {"factId":"r1","type":"OTHER","pageFrom":1,"quote":"部分设备资料缺失"},
                {"factId":"d1","type":"ACCEPTANCE","pageFrom":1,"quote":"2022年8月29日货物到货验收完成"}
                ]}
                """));
        P03EvidenceLedger ledger = compiler.compile(sync);
        assertTrue(ledger.confirmedFacts().stream()
                .anyMatch(f -> "RISK".equals(f.status()) && f.text().contains("资料缺失")));
        assertTrue(ledger.confirmedFacts().stream()
                .anyMatch(f -> "CONFIRMED".equals(f.status())
                        && f.text().contains("2022年8月29日货物到货验收完成")
                        && f.text().contains("不能单独证明终验")));
    }

    private CaseSyncSnapshot loadAcceptanceSync() throws Exception {
        String pack = new ClassPathResource("fixtures/p03/acceptance-rectification-split-fact-pack.json")
                .getContentAsString(StandardCharsets.UTF_8);
        CaseSyncSnapshot sync = new CaseSyncSnapshot();
        sync.setSummary("买卖合同纠纷");
        sync.setAttachmentFactPackNames(List.of("酒泉科技馆航天厅(验收单)甲方给总包方验收.pdf"));
        sync.setAttachmentFactPacks(List.of(pack));
        return sync;
    }
}
