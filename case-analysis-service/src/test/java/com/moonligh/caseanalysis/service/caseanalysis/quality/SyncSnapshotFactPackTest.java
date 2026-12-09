package com.moonligh.caseanalysis.service.caseanalysis.quality;

import static org.junit.jupiter.api.Assertions.assertEquals;

import com.moonligh.caseanalysis.domain.caseanalysis.model.AttachmentSyncPack;
import com.moonligh.caseanalysis.domain.caseanalysis.req.SyncRunReq;
import org.junit.jupiter.api.Test;

class SyncSnapshotFactPackTest {
    @Test
    void retainsFactPackOutsideDigestBudget() {
        AttachmentSyncPack pack = new AttachmentSyncPack();
        pack.setFileName("采购合同.pdf");
        pack.setBody("很短的展示摘要");
        pack.setFactPackJson("{\"transaction\":{\"paymentTerms\":[{\"phase\":\"3.1\"},{\"phase\":\"3.2\"},{\"phase\":\"3.3\"},{\"phase\":\"3.4\"}]}}");
        SyncRunReq req = new SyncRunReq();
        req.setAttachmentPacks(java.util.List.of(pack));

        var snapshot = SyncSnapshotFactory.fromRequest(req);

        assertEquals(1, snapshot.getAttachmentFactPacks().size());
        assertEquals(4, snapshot.getAttachmentFactPacks().get(0).split("phase", -1).length - 1);
    }
}
