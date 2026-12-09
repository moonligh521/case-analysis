package com.moonligh.caseanalysis.service.caseanalysis.quality;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

import com.moonligh.caseanalysis.domain.caseanalysis.model.CaseOrganizeSnapshot;
import com.moonligh.caseanalysis.domain.caseanalysis.model.CaseSyncSnapshot;
import com.moonligh.caseanalysis.infra.caseanalysis.CaseAnalysisSessionDocument;
import java.math.BigDecimal;
import java.util.List;
import org.junit.jupiter.api.Test;

class CaseLedgerProjectorTest {
    @Test
    void separatesAssertedClaimFromProvenAmountAndParsesDamages() {
        CaseOrganizeSnapshot organize = new CaseOrganizeSnapshot();
        organize.setClaims(List.of("请求支付货款12.5万元", "请求支付违约金 3,000 元"));
        organize.setPlaintiffs(List.of("甲公司"));
        CaseAnalysisSessionDocument doc = new CaseAnalysisSessionDocument();
        doc.setOrganize(organize);

        new CaseLedgerProjector().refresh(doc);

        assertEquals(new BigDecimal("125000"), doc.getClaimLedger().get(0).getClaimedAmount());
        assertNull(doc.getClaimLedger().get(0).getProvenAmount());
        assertEquals("LIQUIDATED_DAMAGES", doc.getClaimLedger().get(1).getType());
        assertEquals(new BigDecimal("3000"), doc.getClaimLedger().get(1).getClaimedAmount());
        assertEquals("PENDING_VERIFY", doc.getPartyResolutions().get(0).getStatus());
    }

    @Test
    void onlyUsesExplicitAmountFactToConfirmClaimAndBackfillsPartyEvidence() {
        CaseOrganizeSnapshot organize = new CaseOrganizeSnapshot();
        organize.setClaims(List.of("请求支付货款1000元"));
        organize.setPlaintiffs(List.of("甲公司"));
        CaseSyncSnapshot sync = new CaseSyncSnapshot();
        sync.setAttachmentFactPacks(List.of("""
                {"attachmentId":"contract-1","facts":[
                  {"factId":"payment-term","type":"PAYMENT","quote":"甲公司合同付款节点1000元"},
                  {"factId":"amount-1","type":"ARREARS_AMOUNT","quote":"甲公司确认尚欠1000元，统一社会信用代码91350200MA12345678"},
                  {"factId":"party-1","type":"CONTRACT_PARTY","quote":"甲公司，统一社会信用代码91350200MA12345678"}
                ]}
                """));
        CaseAnalysisSessionDocument doc = new CaseAnalysisSessionDocument();
        doc.setOrganize(organize); doc.setSync(sync);

        new CaseLedgerProjector().refresh(doc);

        assertEquals(new BigDecimal("1000"), doc.getClaimLedger().get(0).getProvenAmount());
        assertEquals(List.of("amount-1"), doc.getClaimLedger().get(0).getEvidenceIds());
        assertEquals("PENDING_VERIFY", doc.getPartyResolutions().get(0).getStatus());
        assertEquals("91350200MA12345678", doc.getPartyResolutions().get(0).getUnifiedSocialCreditCode());
        assertEquals(List.of("CONTRACT"), doc.getPartyResolutions().get(0).getRelationshipTypes());
    }
}
