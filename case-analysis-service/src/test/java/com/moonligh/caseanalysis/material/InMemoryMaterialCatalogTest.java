package com.moonligh.caseanalysis.material;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.moonligh.caseanalysis.common.core.storage.InMemoryObjectStorage;
import com.moonligh.caseanalysis.common.ocr.OcrArtifact;
import com.moonligh.caseanalysis.common.ocr.OcrPage;
import com.moonligh.caseanalysis.common.ocr.OcrStatus;
import com.moonligh.caseanalysis.common.ocr.OcrTable;
import com.moonligh.caseanalysis.common.ocr.RecognitionMetrics;
import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class InMemoryMaterialCatalogTest {

    private InMemoryMaterialCatalog catalog;

    @BeforeEach
    void setUp() {
        catalog = new InMemoryMaterialCatalog(new InMemoryObjectStorage("material"));
    }

    @Test
    void sameAttachmentBindsTwoBusinessScopes() {
        AttachmentRef first = upload("采购合同.pdf", "合同正文");
        catalog.bind(new AttachmentBindingCommand(first.attachmentId(), "CASE_ANALYSIS", "session-a"));
        catalog.bind(new AttachmentBindingCommand(first.attachmentId(), "DRAFT", "draft-b"));

        OcrArtifact ocr = artifact(first.attachmentId(), first.sha256(), "采购合同书");
        catalog.recognize(first.attachmentId(), RecognitionOptions.cached(ocr));
        catalog.confirm(first.attachmentId(), MaterialConfirmation.of("确认稿", "lawyer", "confirm:1"));

        List<MaterialArtifact> analysis = catalog.find(
                new MaterialScope("CASE_ANALYSIS", "session-a"), ArtifactQuery.confirmed());
        List<MaterialArtifact> draft =
                catalog.listConfirmed(new MaterialScope("DRAFT", "draft-b"));

        assertEquals(1, analysis.size());
        assertEquals(1, draft.size());
        assertEquals(analysis.get(0).artifactRevision(), draft.get(0).artifactRevision());
        assertEquals(first.attachmentId(), analysis.get(0).attachmentId());
    }

    @Test
    void reuseSameHashDoesNotRewriteOcr() {
        AttachmentRef first = upload("催款.xlsx", "催款项目信息表 1,016,962.10");
        OcrArtifact ocr = artifact(first.attachmentId(), first.sha256(), "催款项目信息表");
        String revision = catalog.recognize(first.attachmentId(), RecognitionOptions.cached(ocr)).artifactRevision();
        assertEquals(1, catalog.ocrWriteCount());

        AttachmentRef second = upload("催款-副本.xlsx", "催款项目信息表 1,016,962.10");
        OcrArtifact secondAttempt = artifact(second.attachmentId(), second.sha256(), "被篡改的OCR");
        String reused = catalog.recognize(second.attachmentId(), RecognitionOptions.cached(secondAttempt))
                .artifactRevision();

        assertEquals(revision, reused);
        assertEquals(1, catalog.ocrWriteCount());
        assertEquals("催款项目信息表", catalog.getLatestArtifact(second.attachmentId()).ocr().page(1).text());
        assertEquals(revision, catalog.findByRevision(revision).orElseThrow().artifactRevision());
    }

    @Test
    void reconfirmDoesNotChangeHistoricalOcrRevision() {
        AttachmentRef ref = upload("验收单.pdf", "到货验收单 合格");
        String ocrRevision = catalog.recognize(
                        ref.attachmentId(),
                        RecognitionOptions.cached(artifact(ref.attachmentId(), ref.sha256(), "到货验收单")))
                .artifactRevision();
        catalog.bind(new AttachmentBindingCommand(ref.attachmentId(), "CASE_ANALYSIS", "s1"));

        catalog.confirm(ref.attachmentId(), MaterialConfirmation.of("第一稿", "r1", "confirm:1"));
        MaterialArtifact afterFirst = catalog.getLatestArtifact(ref.attachmentId());
        catalog.confirm(ref.attachmentId(), MaterialConfirmation.of("第二稿", "r1", "confirm:2"));
        MaterialArtifact afterSecond = catalog.getLatestArtifact(ref.attachmentId());

        assertEquals(ocrRevision, afterFirst.artifactRevision());
        assertEquals(ocrRevision, afterSecond.artifactRevision());
        assertEquals("confirm:1", afterFirst.confirmationRevision());
        assertEquals("confirm:2", afterSecond.confirmationRevision());
        assertEquals("第一稿", afterFirst.confirmedText());
        assertEquals("第二稿", afterSecond.confirmedText());
        assertNotEquals(afterFirst.confirmationRevision(), afterSecond.confirmationRevision());
        assertEquals("到货验收单", afterSecond.ocr().page(1).text());
        assertTrue(afterSecond.confirmed());
        assertEquals(1, catalog.ocrWriteCount());
        assertEquals(ocrRevision, catalog.findLatest(ref.attachmentId()).orElseThrow().artifactRevision());
        assertTrue(catalog.findLatest("missing").isEmpty());
    }

    @Test
    void forceRecognizeInvalidatesConfirmationBoundToPreviousArtifactRevision() {
        AttachmentRef ref = upload("合同.pdf", "合同正文");
        OcrArtifact first = artifact(ref.attachmentId(), ref.sha256(), "第一版 OCR");
        catalog.recognize(ref.attachmentId(), RecognitionOptions.cached(first));
        catalog.confirm(ref.attachmentId(), MaterialConfirmation.of("律师确认稿", "r1", "confirm:1"));
        assertTrue(catalog.getLatestArtifact(ref.attachmentId()).confirmed());

        OcrArtifact forced = artifact(ref.attachmentId(), ref.sha256(), "第二版 OCR");
        catalog.recognize(ref.attachmentId(), RecognitionOptions.forced(forced));

        MaterialArtifact latest = catalog.getLatestArtifact(ref.attachmentId());
        assertFalse(latest.confirmed());
        assertEquals(null, latest.confirmedText());
        assertEquals("合同.pdf", latest.fileName());
    }

    private AttachmentRef upload(String fileName, String body) {
        byte[] bytes = body.getBytes(StandardCharsets.UTF_8);
        AttachmentRef initiated = catalog.initiateUpload(new UploadCommand(fileName, "application/pdf", bytes.length, null));
        return catalog.completeUpload(
                initiated.attachmentId(),
                UploadCompleteCommand.of(new ByteArrayInputStream(bytes), bytes.length, "application/pdf", null));
    }

    private static OcrArtifact artifact(String attachmentId, String hash, String text) {
        OcrPage page = new OcrPage(
                1,
                OcrStatus.SUCCEEDED,
                text,
                0.9,
                List.of(),
                List.of(new OcrTable(1, "|列|", 0.9)));
        return new OcrArtifact(
                attachmentId,
                "",
                hash,
                OcrStatus.SUCCEEDED,
                List.of(page),
                RecognitionMetrics.fromPages(List.of(page), 1, 1, 10L, false));
    }
}
