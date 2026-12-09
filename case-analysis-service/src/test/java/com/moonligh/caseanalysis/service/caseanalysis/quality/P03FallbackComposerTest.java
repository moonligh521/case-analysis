package com.moonligh.caseanalysis.service.caseanalysis.quality;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.moonligh.caseanalysis.domain.caseanalysis.model.CaseOrganizeSnapshot;
import com.moonligh.caseanalysis.domain.caseanalysis.model.CaseSyncSnapshot;
import java.util.List;
import org.junit.jupiter.api.Test;

class P03FallbackComposerTest {

    private final P03FallbackComposer composer = new P03FallbackComposer();

    @Test
    void producesDegradedSnapshotWithLedgerPhases() {
        CaseSyncSnapshot sync = PaymentPhaseLedgerTest.pageFactsSync();
        sync.setSummary("代理苏州某公司，我方与合肥某公司签订采购合同");
        P03EvidenceLedger ledger = new P03EvidenceLedger(
                PaymentPhaseLedger.from(sync).phases(),
                List.of(),
                List.of(PendingCheckFactory.deterministic(
                        PendingCheckIds.PROJECT_PAYMENT_97,
                        "CONTRACT_PAYMENT",
                        "待补：项目方实际回款凭证（用于核验付款条件是否成就）",
                        "影响付款条件",
                        "test")),
                "h",
                java.util.Set.of());
        CaseOrganizeSnapshot snap = composer.compose(sync, ledger, "P03_LLM_TIMEOUT", "timeout");
        assertEquals("DEGRADED_EVIDENCE_GAP", snap.getOrganizeMode());
        assertEquals("P03_LLM_TIMEOUT", snap.getDegradeReason());
        assertEquals(4, snap.getPaymentPhases().size());
        assertTrue(snap.getPendingChecks().stream().anyMatch(p -> p.contains("项目方实际回款")));
        assertEquals(List.of("苏州某公司"), snap.getPlaintiffs());
        assertEquals(List.of("合肥某公司"), snap.getDefendants());
    }
}
