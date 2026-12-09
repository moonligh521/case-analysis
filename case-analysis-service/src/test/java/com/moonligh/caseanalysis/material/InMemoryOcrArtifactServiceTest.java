package com.moonligh.caseanalysis.material;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

import com.moonligh.caseanalysis.common.core.storage.InMemoryObjectStorage;
import com.moonligh.caseanalysis.common.ocr.OcrArtifact;
import com.moonligh.caseanalysis.common.ocr.OcrBlock;
import com.moonligh.caseanalysis.common.ocr.OcrBox;
import com.moonligh.caseanalysis.common.ocr.OcrPage;
import com.moonligh.caseanalysis.common.ocr.OcrStatus;
import com.moonligh.caseanalysis.common.ocr.OcrTable;
import com.moonligh.caseanalysis.common.ocr.RecognitionMetrics;
import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class InMemoryOcrArtifactServiceTest {

    private InMemoryMaterialCatalog catalog;
    private OcrArtifactService ocr;

    @BeforeEach
    void setUp() {
        catalog = new InMemoryMaterialCatalog(new InMemoryObjectStorage("ocr-rev"));
        ocr = new InMemoryOcrArtifactService(catalog);
    }

    @Test
    void submitReusesCatalogRevisionWithoutAnotherOcrWrite() {
        AttachmentRef contract = uploadAndRecognize("采购合同.pdf", "合同正文", "b-contract");
        assertEquals(1, catalog.ocrWriteCount());

        OcrRevision first = ocr.submit("sess-1", contract.attachmentId());
        OcrRevision again = ocr.submit("sess-1", contract.attachmentId());

        assertEquals(catalog.getLatestArtifact(contract.attachmentId()).artifactRevision(), first.revision());
        assertEquals(first.revision(), again.revision());
        assertEquals(1, catalog.ocrWriteCount());
        assertEquals("COMPLETED", first.status());
        assertNull(first.parentRevision());
    }

    @Test
    void rerunOneAttachmentDoesNotRewriteSiblingOcr() {
        AttachmentRef contract = uploadAndRecognize("采购合同.pdf", "合同正文", "b-contract");
        AttachmentRef acceptance = uploadAndRecognize("验收单.pdf", "到货验收合格", "b-accept");
        ocr.submit("sess-1", contract.attachmentId());
        ocr.submit("sess-1", acceptance.attachmentId());
        String acceptanceRevision = ocr.getLatest("sess-1", acceptance.attachmentId()).revision();
        String contractParent = ocr.getLatest("sess-1", contract.attachmentId()).revision();
        int writesBefore = catalog.ocrWriteCount();

        ocr.rerun("sess-1", contract.attachmentId());

        OcrRevision contractLatest = ocr.getLatest("sess-1", contract.attachmentId());
        assertNotEquals(contractParent, contractLatest.revision());
        assertEquals(contractParent, contractLatest.parentRevision());
        assertEquals(acceptanceRevision, ocr.getLatest("sess-1", acceptance.attachmentId()).revision());
        assertEquals(writesBefore + 1, catalog.ocrWriteCount());
    }

    private AttachmentRef uploadAndRecognize(String fileName, String text, String blockId) {
        byte[] bytes = text.getBytes(StandardCharsets.UTF_8);
        AttachmentRef initiated = catalog.initiateUpload(new UploadCommand(fileName, "application/pdf", bytes.length, null));
        AttachmentRef ref = catalog.completeUpload(
                initiated.attachmentId(),
                UploadCompleteCommand.of(new ByteArrayInputStream(bytes), bytes.length, "application/pdf", null));
        catalog.bind(new AttachmentBindingCommand(ref.attachmentId(), "CASE_ANALYSIS", "sess-1"));
        catalog.recognize(ref.attachmentId(), RecognitionOptions.cached(artifact(ref.attachmentId(), ref.sha256(), text, blockId)));
        catalog.confirm(ref.attachmentId(), MaterialConfirmation.of(text, "lawyer", "confirm:" + blockId));
        return ref;
    }

    static OcrArtifact artifact(String attachmentId, String hash, String text, String blockId) {
        OcrBlock block = new OcrBlock(blockId, 1, "TEXT", text, OcrBox.empty(), 0.9, 1);
        OcrPage page = new OcrPage(
                1,
                OcrStatus.SUCCEEDED,
                text,
                0.9,
                List.of(block),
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
