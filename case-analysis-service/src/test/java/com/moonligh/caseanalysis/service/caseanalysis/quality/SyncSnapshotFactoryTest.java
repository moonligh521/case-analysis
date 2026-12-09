package com.moonligh.caseanalysis.service.caseanalysis.quality;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.moonligh.caseanalysis.domain.caseanalysis.model.AttachmentCriticalSnippet;
import com.moonligh.caseanalysis.domain.caseanalysis.model.AttachmentSyncPack;
import com.moonligh.caseanalysis.domain.caseanalysis.model.CaseSyncSnapshot;
import com.moonligh.caseanalysis.domain.caseanalysis.req.SyncRunReq;
import java.util.List;
import org.junit.jupiter.api.Test;

class SyncSnapshotFactoryTest {

    @Test
    void buildsFromPacksWithoutLlm() {
        SyncRunReq req = new SyncRunReq();
        req.setSummary("用户概要");
        req.setAnalysisFocus("");
        req.setCourt(null);
        req.setJudge("李法官");

        AttachmentSyncPack pack = new AttachmentSyncPack();
        pack.setFileName("合同.pdf");
        pack.setBody("甲方支付货款一百万元，乙方交付设备。");
        AttachmentCriticalSnippet snip = new AttachmentCriticalSnippet();
        snip.setText("100万元");
        pack.setCriticalSnippets(List.of(snip));
        req.setAttachmentPacks(List.of(pack));

        CaseSyncSnapshot snap = SyncSnapshotFactory.fromRequest(req);

        assertEquals("用户概要", snap.getSummary());
        assertEquals("", snap.getAnalysisFocus());
        assertEquals("", snap.getCourt());
        assertEquals("李法官", snap.getJudge());
        assertEquals(1, snap.getAttachmentDigest().size());
        assertTrue(snap.getAttachmentDigest().get(0).startsWith("【合同.pdf】"));
        assertTrue(snap.getAttachmentDigest().get(0).contains("100万元"));
        assertTrue(snap.getAttachmentDigest().get(0).contains("甲方支付"));
    }

    @Test
    void emptyUserFieldsStayEmptyAndTextsFallback() {
        SyncRunReq req = new SyncRunReq();
        req.setAttachmentTexts(List.of("借条载明借款五万元"));

        CaseSyncSnapshot snap = SyncSnapshotFactory.fromRequest(req);

        assertEquals("", snap.getSummary());
        assertEquals("", snap.getAnalysisFocus());
        assertEquals(1, snap.getAttachmentDigest().size());
        assertTrue(snap.getAttachmentDigest().get(0).contains("五万元"));
        assertFalse(snap.getAttachmentDigest().get(0).isBlank());
    }

    @Test
    void truncatesLongBody() {
        SyncRunReq req = new SyncRunReq();
        AttachmentSyncPack pack = new AttachmentSyncPack();
        pack.setFileName("长文.pdf");
        pack.setBody("甲".repeat(AttachmentDigestBuilder.PER_ITEM_MAX + 100));
        req.setAttachmentPacks(List.of(pack));

        CaseSyncSnapshot snap = SyncSnapshotFactory.fromRequest(req);
        String digest = snap.getAttachmentDigest().get(0);
        assertTrue(digest.length() <= AttachmentDigestBuilder.PER_ITEM_MAX + 8);
        assertTrue(digest.endsWith("…"));
    }
}
