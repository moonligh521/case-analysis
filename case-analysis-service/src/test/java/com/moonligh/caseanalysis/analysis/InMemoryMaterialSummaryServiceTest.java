package com.moonligh.caseanalysis.analysis;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.moonligh.caseanalysis.common.core.storage.InMemoryObjectStorage;
import com.moonligh.caseanalysis.common.ocr.OcrArtifact;
import com.moonligh.caseanalysis.common.ocr.OcrBlock;
import com.moonligh.caseanalysis.common.ocr.OcrBox;
import com.moonligh.caseanalysis.common.ocr.OcrPage;
import com.moonligh.caseanalysis.common.ocr.OcrStatus;
import com.moonligh.caseanalysis.common.ocr.OcrTable;
import com.moonligh.caseanalysis.common.ocr.RecognitionMetrics;
import com.moonligh.caseanalysis.material.AttachmentBindingCommand;
import com.moonligh.caseanalysis.material.AttachmentRef;
import com.moonligh.caseanalysis.material.InMemoryMaterialCatalog;
import com.moonligh.caseanalysis.material.InMemoryOcrArtifactService;
import com.moonligh.caseanalysis.material.MaterialConfirmation;
import com.moonligh.caseanalysis.material.OcrArtifactService;
import com.moonligh.caseanalysis.material.OcrRevision;
import com.moonligh.caseanalysis.material.RecognitionOptions;
import com.moonligh.caseanalysis.material.UploadCommand;
import com.moonligh.caseanalysis.material.UploadCompleteCommand;
import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class InMemoryMaterialSummaryServiceTest {

    private InMemoryMaterialCatalog catalog;
    private OcrArtifactService ocr;
    private MaterialSummaryService summary;
    private FactSourceCoverageGate coverage;

    @BeforeEach
    void setUp() {
        catalog = new InMemoryMaterialCatalog(new InMemoryObjectStorage("p02-rev"));
        ocr = new InMemoryOcrArtifactService(catalog);
        summary = new InMemoryMaterialSummaryService(catalog);
        coverage = new DefaultFactSourceCoverageGate();
    }

    @Test
    void summaryRerunDoesNotTriggerOcr() {
        AttachmentRef contract = upload("采购合同.pdf", "合同正文", "b-contract");
        ocr.submit("sess-1", contract.attachmentId());
        int writes = catalog.ocrWriteCount();
        String ocrRevision = ocr.getLatest("sess-1", contract.attachmentId()).revision();

        FactSummaryRevision first = summary.summarize("sess-1", List.of(contract.attachmentId()));
        FactSummaryRevision rerun = summary.rerun("sess-1", List.of(contract.attachmentId()), "user-edit");

        assertEquals(writes, catalog.ocrWriteCount());
        assertEquals(ocrRevision, ocr.getLatest("sess-1", contract.attachmentId()).revision());
        assertEquals(first.revision(), rerun.parentRevision());
        assertNotEquals(first.revision(), rerun.revision());
        assertTrue(rerun.facts().stream().allMatch(fact -> ConfirmedFact.CONFIRMED.equals(fact.status())));
    }

    @Test
    void oneAttachmentOcrChangeInvalidatesOnlyRelatedFacts() {
        AttachmentRef contract = upload("采购合同.pdf", "合同正文", "b-contract");
        AttachmentRef acceptance = upload("验收单.pdf", "到货验收合格", "b-accept");
        ocr.submit("sess-1", contract.attachmentId());
        ocr.submit("sess-1", acceptance.attachmentId());
        summary.summarize("sess-1", List.of(contract.attachmentId(), acceptance.attachmentId()));
        String acceptanceOcr = ocr.getLatest("sess-1", acceptance.attachmentId()).revision();

        ocr.rerun("sess-1", contract.attachmentId());
        summary.invalidateAttachment("sess-1", contract.attachmentId());

        FactSummaryRevision latest = summary.getLatest("sess-1");
        assertEquals(FactSummaryRevision.STALE, latest.status());
        assertTrue(latest.facts().stream()
                .filter(fact -> fact.sources().stream().anyMatch(src -> contract.attachmentId().equals(src.attachmentId())))
                .allMatch(fact -> ConfirmedFact.STALE.equals(fact.status())));
        assertTrue(latest.facts().stream()
                .filter(fact -> fact.sources().stream().anyMatch(src -> acceptance.attachmentId().equals(src.attachmentId())))
                .allMatch(fact -> ConfirmedFact.CONFIRMED.equals(fact.status())));
        assertEquals(acceptanceOcr, ocr.getLatest("sess-1", acceptance.attachmentId()).revision());
    }

    @Test
    void confirmedFactsLocateToAttachmentAndPage() {
        AttachmentRef contract = upload("采购合同.pdf", "合同正文", "b-contract");
        ocr.submit("sess-1", contract.attachmentId());
        FactSummaryRevision created = summary.summarize("sess-1", List.of(contract.attachmentId()));
        ConfirmedFact fact = created.facts().get(0);
        FactSourceAnchor located = created.locate(fact.sources().get(0).sourceId()).orElseThrow();

        assertEquals(contract.attachmentId(), located.attachmentId());
        assertEquals(1, located.pageNo());
        assertEquals("b-contract", located.blockId());
        OcrRevision ocrRevision = ocr.getLatest("sess-1", contract.attachmentId());
        FactSourceCoverageGate.GateResult result = coverage.validate(created, List.of(ocrRevision));
        assertTrue(result.passed());
    }

    @Test
    void coverageGateFailsClosedWhenSourceMissing() {
        FactSummaryRevision orphan = new FactSummaryRevision(
                "sess-1",
                "fact-v1",
                null,
                FactSummaryRevision.CURRENT,
                List.of(),
                List.of(new ConfirmedFact("f1", "无来源事实", ConfirmedFact.CONFIRMED, List.of())));
        FactSourceCoverageGate.GateResult result = coverage.validate(orphan, List.of());
        assertFalse(result.passed());
        assertEquals("SOURCE_MISSING", result.code());
    }

    private AttachmentRef upload(String fileName, String text, String blockId) {
        byte[] bytes = text.getBytes(StandardCharsets.UTF_8);
        AttachmentRef initiated = catalog.initiateUpload(new UploadCommand(fileName, "application/pdf", bytes.length, null));
        AttachmentRef ref = catalog.completeUpload(
                initiated.attachmentId(),
                UploadCompleteCommand.of(new ByteArrayInputStream(bytes), bytes.length, "application/pdf", null));
        catalog.bind(new AttachmentBindingCommand(ref.attachmentId(), "CASE_ANALYSIS", "sess-1"));
        catalog.recognize(
                ref.attachmentId(),
                RecognitionOptions.cached(artifact(ref.attachmentId(), ref.sha256(), text, blockId)));
        catalog.confirm(ref.attachmentId(), MaterialConfirmation.of(text, "lawyer", "confirm:" + blockId));
        return ref;
    }

    private static OcrArtifact artifact(String attachmentId, String hash, String text, String blockId) {
        OcrBlock block = new OcrBlock(blockId, 1, "TEXT", text, OcrBox.empty(), 0.9, 1);
        OcrPage page = new OcrPage(
                1, OcrStatus.SUCCEEDED, text, 0.9, List.of(block), List.of(new OcrTable(1, "|列|", 0.9)));
        return new OcrArtifact(
                attachmentId, "", hash, OcrStatus.SUCCEEDED, List.of(page),
                RecognitionMetrics.fromPages(List.of(page), 1, 1, 10L, false));
    }
}
