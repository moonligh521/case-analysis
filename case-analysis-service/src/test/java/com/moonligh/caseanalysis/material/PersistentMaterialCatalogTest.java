package com.moonligh.caseanalysis.material;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.moonligh.caseanalysis.common.core.storage.InMemoryObjectStorage;
import com.moonligh.caseanalysis.common.ocr.OcrArtifact;
import com.moonligh.caseanalysis.common.ocr.OcrPage;
import com.moonligh.caseanalysis.common.ocr.OcrStatus;
import com.moonligh.caseanalysis.common.ocr.RecognitionMetrics;
import com.moonligh.caseanalysis.infra.docparse.MaterialUserRevision;
import com.moonligh.caseanalysis.infra.docparse.MaterialUserRevisionService;
import java.io.ByteArrayInputStream;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;

class PersistentMaterialCatalogTest {

    @Test
    void jdbcConfirmationOnlyAppliesToMatchingArtifactRevision() {
        MaterialUserRevisionService revisions = mock(MaterialUserRevisionService.class);
        PersistentMaterialCatalog catalog =
                new PersistentMaterialCatalog(new InMemoryObjectStorage("material"), revisions);
        byte[] body = "合同".getBytes(java.nio.charset.StandardCharsets.UTF_8);
        AttachmentRef pending = catalog.initiateUpload(
                new UploadCommand("合同.pdf", "application/pdf", body.length, null));
        AttachmentRef ref = catalog.completeUpload(
                pending.attachmentId(),
                UploadCompleteCommand.of(
                        new ByteArrayInputStream(body), body.length, "application/pdf", null));
        String firstRevision = catalog.recognize(
                ref.attachmentId(), RecognitionOptions.cached(artifact(ref, "第一版"))).artifactRevision();
        when(revisions.current(ref.attachmentId())).thenReturn(Optional.of(MaterialUserRevision.builder()
                .attachmentId(ref.attachmentId())
                .revisionNo(1)
                .confirmedText("律师确认稿")
                .sourcePipelineVersion(firstRevision)
                .current(true)
                .build()));
        assertTrue(catalog.findLatest(ref.attachmentId()).orElseThrow().confirmed());

        catalog.recognize(ref.attachmentId(), RecognitionOptions.forced(artifact(ref, "第二版")));

        assertFalse(catalog.findLatest(ref.attachmentId()).orElseThrow().confirmed());
    }

    @Test
    void blankSourcePipelineStillTreatsConfirmedTextAsConfirmed() {
        MaterialUserRevisionService revisions = mock(MaterialUserRevisionService.class);
        PersistentMaterialCatalog catalog =
                new PersistentMaterialCatalog(new InMemoryObjectStorage("material"), revisions);
        byte[] body = "合同".getBytes(java.nio.charset.StandardCharsets.UTF_8);
        AttachmentRef pending = catalog.initiateUpload(
                new UploadCommand("合同.pdf", "application/pdf", body.length, null));
        AttachmentRef ref = catalog.completeUpload(
                pending.attachmentId(),
                UploadCompleteCommand.of(
                        new ByteArrayInputStream(body), body.length, "application/pdf", null));
        catalog.recognize(ref.attachmentId(), RecognitionOptions.cached(artifact(ref, "正文")));
        when(revisions.current(ref.attachmentId())).thenReturn(Optional.of(MaterialUserRevision.builder()
                .attachmentId(ref.attachmentId())
                .revisionNo(1)
                .confirmedText("律师确认稿")
                .sourcePipelineVersion(null)
                .current(true)
                .build()));

        assertTrue(catalog.findLatest(ref.attachmentId()).orElseThrow().confirmed());
    }

    private static OcrArtifact artifact(AttachmentRef ref, String text) {
        OcrPage page = new OcrPage(1, OcrStatus.SUCCEEDED, text, 0.9, List.of(), List.of());
        return new OcrArtifact(
                ref.attachmentId(), "", ref.sha256(), OcrStatus.SUCCEEDED, List.of(page),
                RecognitionMetrics.fromPages(List.of(page), 1, 1, 1L, false));
    }
}
