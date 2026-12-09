package com.moonligh.caseanalysis.service.caseanalysis.pipeline;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;

import com.moonligh.caseanalysis.domain.caseanalysis.model.AttachmentSyncPack;
import com.moonligh.caseanalysis.domain.caseanalysis.req.SyncRunReq;
import com.moonligh.caseanalysis.infra.caseanalysis.CaseAnalysisSessionDocument;
import com.moonligh.caseanalysis.infra.caseanalysis.CaseAnalysisSessionRepository;
import com.moonligh.caseanalysis.service.caseanalysis.CaseAnalysisSupport;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

class SyncStageAttachmentIdsTest {

    @Test
    void collectsDistinctAttachmentIdsFromPacks() {
        CaseAnalysisSupport support = mock(CaseAnalysisSupport.class);
        CaseAnalysisSessionRepository repo = mock(CaseAnalysisSessionRepository.class);
        SyncStage stage = new SyncStage(support, repo);

        AttachmentSyncPack a = new AttachmentSyncPack();
        a.setAttachmentId("att-a");
        a.setFileName("采购合同.pdf");
        a.setBody("x");
        AttachmentSyncPack dup = new AttachmentSyncPack();
        dup.setAttachmentId("att-a");
        dup.setFileName("采购合同.pdf");
        dup.setBody("x");
        AttachmentSyncPack b = new AttachmentSyncPack();
        b.setAttachmentId("att-b");
        b.setFileName("验收单.pdf");
        b.setBody("y");
        AttachmentSyncPack blank = new AttachmentSyncPack();
        blank.setFileName("legacy.txt");
        blank.setBody("z");

        SyncRunReq req = new SyncRunReq();
        req.setSessionId("s1");
        req.setAttachmentPacks(List.of(a, dup, b, blank));

        CaseAnalysisSessionDocument doc = new CaseAnalysisSessionDocument();
        doc.setSessionId("s1");
        CaseAnalysisContext ctx = new CaseAnalysisContext();
        ctx.setDoc(doc);
        ctx.setSyncReq(req);

        stage.run(ctx);

        assertEquals(List.of("att-a", "att-b"), doc.getAttachmentIds());
        ArgumentCaptor<CaseAnalysisSessionDocument> cap =
                ArgumentCaptor.forClass(CaseAnalysisSessionDocument.class);
        verify(repo).update(cap.capture());
        assertEquals(List.of("att-a", "att-b"), cap.getValue().getAttachmentIds());
    }
}
