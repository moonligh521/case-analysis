package com.moonligh.caseanalysis.service.caseanalysis.quality;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.moonligh.caseanalysis.common.ocr.OcrArtifact;
import com.moonligh.caseanalysis.common.ocr.OcrPage;
import com.moonligh.caseanalysis.common.ocr.OcrStatus;
import com.moonligh.caseanalysis.common.ocr.RecognitionMetrics;
import com.moonligh.caseanalysis.domain.caseanalysis.model.AttachmentSyncPack;
import com.moonligh.caseanalysis.domain.caseanalysis.model.NodeQualityContext;
import com.moonligh.caseanalysis.domain.caseanalysis.req.SyncRunReq;
import com.moonligh.caseanalysis.material.MaterialArtifact;
import com.moonligh.caseanalysis.material.MaterialArtifactQuery;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;

class MaterialQualityContextProjectorTest {

    @Test
    void nonPositivePageNumberRemainsVisibleAndIsNotRecoverable() {
        OcrPage failedPage = new OcrPage(0, OcrStatus.FAILED, "", 0.2D, List.of(), List.of());
        OcrArtifact ocr = new OcrArtifact(
                "att-1",
                "ocr:1",
                "hash",
                OcrStatus.FAILED,
                List.of(failedPage),
                RecognitionMetrics.fromPages(List.of(failedPage), 1, 0, null, false));
        MaterialArtifact artifact = new MaterialArtifact("att-1", "ocr:1", ocr, true, "confirm:1");
        MaterialArtifactQuery query = mock(MaterialArtifactQuery.class);
        when(query.findLatest("att-1")).thenReturn(Optional.of(artifact));

        AttachmentSyncPack pack = new AttachmentSyncPack();
        pack.setAttachmentId("att-1");
        pack.setOcrArtifactRevision("ocr:1");
        SyncRunReq req = new SyncRunReq();
        req.setAttachmentPacks(List.of(pack));

        NodeQualityContext context =
                new MaterialQualityContextProjector(query).p01("session", "run", "step", req);

        assertEquals(1, context.getOcrPages().size());
        assertEquals(0, context.getOcrPages().get(0).getPageNo());
        assertFalse(context.getOcrPages().get(0).isRecoverable());
    }

    @Test
    void selectedAttachmentsWithoutPacksStillProjectConfirmedOcrPages() {
        OcrPage page = new OcrPage(1, OcrStatus.SUCCEEDED, "甲方付款金额盖章", 0.9D, List.of(), List.of());
        OcrArtifact ocr = new OcrArtifact(
                "att-1",
                "ocr:1",
                "hash",
                OcrStatus.SUCCEEDED,
                List.of(page),
                RecognitionMetrics.fromPages(List.of(page), 1, 1, null, false));
        MaterialArtifact artifact = new MaterialArtifact("att-1", "ocr:1", ocr, true, "confirm:1");
        MaterialArtifactQuery query = mock(MaterialArtifactQuery.class);
        when(query.findLatest("att-1")).thenReturn(Optional.of(artifact));

        com.moonligh.caseanalysis.domain.caseanalysis.model.CaseSyncSnapshot sync =
                new com.moonligh.caseanalysis.domain.caseanalysis.model.CaseSyncSnapshot();
        sync.setSelectedAttachments(List.of(java.util.Map.of(
                "attachmentId", "att-1",
                "fileName", "采购合同.pdf")));

        NodeQualityContext context =
                new MaterialQualityContextProjector(query).p01FromSync("session", "run", "step", sync);

        assertEquals(1, context.getOcrPages().size());
        assertEquals("MANUAL_CONFIRMED", context.getOcrPages().get(0).getStatus());
        assertTrue(context.getOcrPages().get(0).getConfidence() >= 0.85D);
    }
}
