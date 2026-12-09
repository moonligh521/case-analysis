package com.moonligh.caseanalysis.service.caseanalysis.quality;

import static org.junit.jupiter.api.Assertions.assertEquals;

import com.moonligh.caseanalysis.domain.caseanalysis.model.CaseSyncSnapshot;
import com.moonligh.caseanalysis.domain.caseanalysis.req.SyncRunReq;
import java.util.List;
import org.junit.jupiter.api.Test;

class SyncUserFieldPreserverTest {

    @Test
    void modelRewriteDiscardedKeepsUserValues() {
        CaseSyncSnapshot snap = new CaseSyncSnapshot();
        snap.setSummary("模型改写的【案件主体】长文");
        snap.setAnalysisFocus("模型编的重点");
        snap.setCourt("模型法院");
        snap.setJudge("模型法官");
        snap.setAttachmentDigest(List.of("附件digest保留"));

        SyncRunReq req = new SyncRunReq();
        req.setSummary("用户原文概要");
        req.setAnalysisFocus("用户重点");
        req.setCourt("合肥中院");
        req.setJudge("张三");

        SyncUserFieldPreserver.apply(snap, req);

        assertEquals("用户原文概要", snap.getSummary());
        assertEquals("用户重点", snap.getAnalysisFocus());
        assertEquals("合肥中院", snap.getCourt());
        assertEquals("张三", snap.getJudge());
        assertEquals(List.of("附件digest保留"), snap.getAttachmentDigest());
    }

    @Test
    void blankUserFieldsStayBlank() {
        CaseSyncSnapshot snap = new CaseSyncSnapshot();
        snap.setSummary("模型瞎填的概要");
        snap.setAnalysisFocus("模型重点");
        snap.setCourt("模型法院");
        snap.setJudge("模型法官");

        SyncRunReq req = new SyncRunReq();
        req.setSummary("");
        req.setAnalysisFocus(null);
        req.setCourt("");
        req.setJudge(null);

        SyncUserFieldPreserver.apply(snap, req);

        assertEquals("", snap.getSummary());
        assertEquals("", snap.getAnalysisFocus());
        assertEquals("", snap.getCourt());
        assertEquals("", snap.getJudge());
    }
}
