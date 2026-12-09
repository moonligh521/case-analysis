package com.moonligh.caseanalysis.infra.material;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;

import com.moonligh.caseanalysis.common.core.storage.InMemoryObjectStorage;
import com.moonligh.caseanalysis.common.ocr.OcrArtifact;
import com.moonligh.caseanalysis.infra.docparse.PageRecognizeStatus;
import com.moonligh.caseanalysis.infra.docparse.RecognitionResult;
import com.moonligh.caseanalysis.infra.docparse.RecognizeJobStatus;
import com.moonligh.caseanalysis.infra.docparse.RecognizedPage;
import com.moonligh.caseanalysis.infra.ocr.OcrArtifactAssembler;
import com.moonligh.caseanalysis.material.InMemoryMaterialCatalog;
import com.moonligh.caseanalysis.material.RecognitionOptions;
import com.moonligh.caseanalysis.material.UploadCommand;
import com.moonligh.caseanalysis.material.UploadCompleteCommand;
import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import java.util.List;
import org.junit.jupiter.api.Test;

class MaterialOcrPublishFacadeTest {

    @Test
    void assemblerArtifactIsFrozenAsImmutableRevision() {
        InMemoryMaterialCatalog catalog = new InMemoryMaterialCatalog(new InMemoryObjectStorage("m"));
        byte[] bytes = "采购合同书".getBytes(StandardCharsets.UTF_8);
        var initiated = catalog.initiateUpload(new UploadCommand("采购合同.pdf", "application/pdf", bytes.length, null));
        var stored = catalog.completeUpload(
                initiated.attachmentId(),
                UploadCompleteCommand.of(
                        new ByteArrayInputStream(bytes), bytes.length, "application/pdf", null));
        RecognitionResult recognition = RecognitionResult.builder()
                .fileName("采购合同.pdf")
                .contentHash(stored.sha256())
                .status(RecognizeJobStatus.SUCCESS)
                .pageTotal(1)
                .pageSuccess(1)
                .pages(List.of(RecognizedPage.builder()
                        .pageNo(1)
                        .status(PageRecognizeStatus.SUCCESS)
                        .ocrText("采购合同书")
                        .ocrConfidence(0.92)
                        .build()))
                .build();
        OcrArtifact artifact = new OcrArtifactAssembler()
                .fromRecognition(stored.attachmentId(), "", recognition);

        String revision = catalog.recognize(stored.attachmentId(), RecognitionOptions.cached(artifact))
                .artifactRevision();
        assertEquals(revision, catalog.getLatestArtifact(stored.attachmentId()).artifactRevision());
        assertSame(
                catalog.getLatestArtifact(stored.attachmentId()).ocr(),
                catalog.findByRevision(revision).orElseThrow().ocr());
    }
}
