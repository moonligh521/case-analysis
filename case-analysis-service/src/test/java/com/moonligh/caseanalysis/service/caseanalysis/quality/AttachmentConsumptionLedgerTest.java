package com.moonligh.caseanalysis.service.caseanalysis.quality;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.moonligh.caseanalysis.domain.caseanalysis.model.CaseAnalysisResults;
import com.moonligh.caseanalysis.domain.caseanalysis.model.CaseSyncSnapshot;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

class AttachmentConsumptionLedgerTest {

    @Test
    void seedsAcceptanceAndDunningAndDoesNotLeaveUploadsInToCollect() {
        CaseSyncSnapshot sync = new CaseSyncSnapshot();
        sync.setAttachmentDigest(List.of(
                "【采购合同.pdf】页段原子事实已持久化",
                "【验收单.pdf】页段原子事实已持久化",
                "【酒泉科技馆航天厅(验收单)甲方给总包方验收.pdf】页段原子事实已持久化",
                "【催款项目信息表（合肥某公司）苏州创科.xlsx】页段原子事实已持久化"));
        sync.setAttachmentFactPacks(List.of(
                "{\"attachmentId\":\"a1\",\"facts\":[{\"factId\":\"f1\",\"type\":\"PAYMENT\"}]}",
                "{\"attachmentId\":\"a2\",\"facts\":[{\"factId\":\"f2\",\"type\":\"ACCEPTANCE\"}]}",
                "{\"attachmentId\":\"a3\",\"facts\":[{\"factId\":\"f3\",\"type\":\"ACCEPTANCE\"}]}",
                "{\"attachmentId\":\"a4\",\"facts\":[{\"factId\":\"f4\",\"type\":\"PAYMENT\"}]}"));
        AttachmentConsumptionLedger ledger = AttachmentConsumptionLedger.from(sync);
        assertTrue(ledger.entries().stream().anyMatch(e -> e.fileName().contains("验收单.pdf") && !e.fileName().contains("酒泉")));
        assertTrue(ledger.entries().stream().anyMatch(e -> e.fileName().contains("酒泉") && e.evidenceRole().contains("待核验")));
        assertTrue(ledger.entries().stream().anyMatch(e -> e.fileName().contains("催款") && e.evidenceRole().contains("欠款")));

        CaseAnalysisResults.EvidenceBlock ev = new CaseAnalysisResults.EvidenceBlock();
        ev.setExisting(new ArrayList<>(List.of(Map.of("name", "采购合同.pdf", "purpose", "合同"))));
        ev.setToCollect(new ArrayList<>(List.of(Map.of("name", "到货验收单", "purpose", "证明验收"))));
        ledger.seedEvidence(ev);
        assertTrue(ev.getExisting().stream().anyMatch(m -> String.valueOf(m.get("name")).contains("验收")));
        assertFalse(ledger.uploadedListedAsToCollect(ev));
        assertTrue(ev.getToCollect() == null || ev.getToCollect().isEmpty()
                || ev.getToCollect().stream().noneMatch(m -> String.valueOf(m.get("name")).contains("验收")));
    }
}
