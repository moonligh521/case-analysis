package com.moonligh.caseanalysis.service.caseanalysis.quality;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.moonligh.caseanalysis.domain.caseanalysis.model.CaseOrganizeSnapshot;
import com.moonligh.caseanalysis.domain.caseanalysis.model.CaseSyncSnapshot;
import java.util.List;
import org.junit.jupiter.api.Test;

class P03PartyInferenceTest {

    @Test
    void infersPartiesFromUserSummary() {
        CaseSyncSnapshot sync = new CaseSyncSnapshot();
        sync.setSummary(
                "代理苏州某公司 2022年7月11日，我方与合肥某公司签订《科普展品采购项目采购合同书》，对方尚欠款项1,016,962.1元。");
        CaseOrganizeSnapshot snap = new CaseOrganizeSnapshot();
        P03PartyInference.apply(snap, sync);
        assertEquals(List.of("苏州某公司"), snap.getPlaintiffs());
        assertEquals(List.of("合肥某公司"), snap.getDefendants());
    }

    @Test
    void infersPartiesFromFactPackPartyQuotes() {
        CaseSyncSnapshot sync = new CaseSyncSnapshot();
        sync.setAttachmentFactPacks(List.of("""
                {"facts":[
                 {"type":"PARTY","quote":"甲方：合肥有限公司"},
                 {"type":"PARTY","quote":"乙方：苏州有限公司"}
                ]}
                """));
        CaseOrganizeSnapshot snap = new CaseOrganizeSnapshot();
        P03PartyInference.apply(snap, sync);
        assertEquals(List.of("苏州有限公司"), snap.getPlaintiffs());
        assertEquals(List.of("合肥有限公司"), snap.getDefendants());
    }

    @Test
    void fallbackComposerPassesOutputGuardForContractDisputeSummary() {
        CaseSyncSnapshot sync = new CaseSyncSnapshot();
        sync.setSummary(
                "代理苏州某公司 2022年7月11日，我方与合肥某公司签订采购合同，对方尚欠款项1,016,962.1元。");
        P03EvidenceLedger ledger = new P03EvidenceLedger(
                PaymentPhaseLedger.from(PaymentPhaseLedgerTest.pageFactsSync()).phases(),
                List.of(),
                List.of(PendingCheckFactory.deterministic(
                        PendingCheckIds.PROJECT_PAYMENT_97,
                        "CONTRACT_PAYMENT",
                        "待补：项目方实际回款凭证（用于核验付款条件是否成就）",
                        "影响付款条件",
                        "test")),
                "h",
                java.util.Set.of());
        CaseOrganizeSnapshot snap = new P03FallbackComposer().compose(sync, ledger, "P03_LLM_TIMEOUT", "timeout");
        OrganizePartyClaimSanitizer.sanitize(snap);
        OrganizeFactSeedGuard.apply(snap);
        OrganizeOutputGuard.apply(snap);
        assertTrue(!snap.getPlaintiffs().isEmpty());
        assertTrue(!snap.getDefendants().isEmpty());
        assertTrue(!snap.getFacts().isEmpty());
    }
}
