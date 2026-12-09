package com.moonligh.caseanalysis.service.caseanalysis.quality;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.moonligh.caseanalysis.domain.caseanalysis.model.CaseSyncSnapshot;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

class P03NarrativePayloadCompilerTest {

    private final P03NarrativePayloadCompiler compiler = new P03NarrativePayloadCompiler(
            new ObjectMapper(), defaultProperties());

    private static P03Properties defaultProperties() {
        P03Properties p = new P03Properties();
        p.setMaxNarrativeFacts(14);
        p.setMaxSupplementFacts(8);
        return p;
    }

    @Test
    void limitsFactsInPayload() {
        CaseSyncSnapshot sync = new CaseSyncSnapshot();
        sync.setSummary("测试案件");
        List<EvidenceFact> facts = new ArrayList<>();
        for (int i = 0; i < 100; i++) {
            facts.add(new EvidenceFact("CONTRACT", "事实" + i, "m", "f" + i, 1, "CONFIRMED"));
        }
        P03EvidenceLedger ledger = new P03EvidenceLedger(List.of(), facts, List.of(), "hash", java.util.Set.of());
        P03NarrativePayload payload = compiler.compile(sync, ledger);
        assertTrue(payload.factCount() <= 14);
        assertTrue(payload.payload().length() <= P03NarrativePayloadCompiler.INPUT_CHAR_BUDGET + 40);
        assertTrue(payload.payload().contains("brevity"));
        assertFalse(payload.payload().contains("riskSignals"));
    }

    @Test
    void includesAcceptanceRiskInPayload() {
        CaseSyncSnapshot sync = new CaseSyncSnapshot();
        sync.setSummary("验收争议");
        EvidenceFact risk = new EvidenceFact("ACCEPTANCE", "验收存在整改/关联待核：资料缺失", "验收单", "a1", 2, "RISK");
        P03EvidenceLedger ledger = new P03EvidenceLedger(List.of(), List.of(risk), List.of(), "h", java.util.Set.of());
        P03NarrativePayload payload = compiler.compile(sync, ledger);
        assertTrue(payload.payload().contains("RISK"));
        assertTrue(payload.payload().contains("验收存在整改"));
    }

    @Test
    void paymentPhasesNotDuplicatedInPrompt() {
        CaseSyncSnapshot sync = PaymentPhaseLedgerTest.pageFactsSync();
        P03EvidenceLedgerCompiler ledgerCompiler = new P03EvidenceLedgerCompiler(
                new ObjectMapper(),
                new ContractScenarioRouter(),
                List.of(new AcceptanceEvidenceExtractor(), new WarrantyEvidenceExtractor(), new GenericContractEvidenceExtractor()));
        P03EvidenceLedger ledger = ledgerCompiler.compile(sync);
        P03NarrativePayload payload = compiler.compile(sync, ledger);
        assertTrue(payload.payload().contains("paymentPlanProvidedBySystem"));
        assertFalse(payload.payload().contains("435840.90"));
    }

    @Test
    void payloadIsAlwaysValidJson() throws Exception {
        CaseSyncSnapshot sync = new CaseSyncSnapshot();
        sync.setSummary("测试");
        List<EvidenceFact> facts = new ArrayList<>();
        for (int i = 0; i < 100; i++) {
            facts.add(new EvidenceFact("CONTRACT", "长事实描述".repeat(15) + i, "材料" + i, "f" + i, 1, "CONFIRMED"));
        }
        P03EvidenceLedger ledger = new P03EvidenceLedger(List.of(), facts, List.of(), "hash", java.util.Set.of());
        P03NarrativePayload payload = compiler.compile(sync, ledger);
        int brace = payload.payload().indexOf('{');
        new ObjectMapper().readTree(payload.payload().substring(brace));
        assertTrue(payload.payload().length() <= P03NarrativePayloadCompiler.INPUT_CHAR_BUDGET + 40);
    }
}
