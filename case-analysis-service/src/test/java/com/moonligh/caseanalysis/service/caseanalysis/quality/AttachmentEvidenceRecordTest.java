package com.moonligh.caseanalysis.service.caseanalysis.quality;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.moonligh.caseanalysis.domain.caseanalysis.model.AttachmentEvidenceRecord;
import com.moonligh.caseanalysis.domain.caseanalysis.model.CaseSyncSnapshot;
import java.util.List;
import org.junit.jupiter.api.Test;

class AttachmentEvidenceRecordTest {

    @Test
    void keepsTwoAcceptanceAttachmentsSeparate() {
        CaseSyncSnapshot sync = new CaseSyncSnapshot();
        sync.setAttachmentDigest(List.of(
                "【验收单.pdf】到货验收",
                "【酒泉科技馆航天厅(验收单)甲方给总包方验收.pdf】辅助验收"));
        sync.setAttachmentFactPacks(List.of(
                """
                {"attachmentId":"a1","facts":[{"factId":"f1","type":"ACCEPTANCE","pageFrom":1}]}
                """,
                """
                {"attachmentId":"a2","facts":[{"factId":"f2","type":"ACCEPTANCE","pageFrom":1}]}
                """));
        var records = new AttachmentEvidenceCatalog().fromSync(sync);
        assertEquals(2, records.size());
        assertNotEquals(records.get(0).getFileName(), records.get(1).getFileName());
        assertTrue(records.stream().anyMatch(r -> r.getFileName().contains("验收单.pdf")));
        assertTrue(records.stream().anyMatch(r -> r.getFileName().contains("酒泉")));
    }

    @Test
    void usesPackNamesWhenDigestDoesNotContainEveryAttachment() {
        CaseSyncSnapshot sync = new CaseSyncSnapshot();
        sync.setAttachmentDigest(List.of("【采购合同.pdf】合同"));
        sync.setAttachmentFactPacks(List.of(
                "{\"attachmentId\":\"a1\",\"facts\":[{\"factId\":\"f1\",\"type\":\"PAYMENT\",\"pageFrom\":1}]}",
                "{\"attachmentId\":\"a2\",\"facts\":[{\"factId\":\"f2\",\"type\":\"ACCEPTANCE\",\"pageFrom\":1}]}"));
        sync.setAttachmentFactPackNames(List.of("采购合同.pdf", "验收单.pdf"));

        var records = new AttachmentEvidenceCatalog().fromSync(sync);

        assertEquals(2, records.size());
        assertTrue(records.stream().anyMatch(r -> "验收单.pdf".equals(r.getFileName())
                && "到货验收依据".equals(r.getEvidenceRole())));
    }
}
