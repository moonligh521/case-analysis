package com.moonligh.caseanalysis.service.caseanalysis;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.moonligh.caseanalysis.analysis.CaseNodeRun;
import com.moonligh.caseanalysis.analysis.ConfirmedFact;
import com.moonligh.caseanalysis.analysis.FactSummaryRevision;
import com.moonligh.caseanalysis.analysis.InMemoryCaseRunScheduler;
import com.moonligh.caseanalysis.analysis.InMemoryMaterialSummaryService;
import com.moonligh.caseanalysis.analysis.MaterialSummaryService;
import com.moonligh.caseanalysis.common.core.storage.InMemoryObjectStorage;
import com.moonligh.caseanalysis.common.ocr.OcrArtifact;
import com.moonligh.caseanalysis.common.ocr.OcrBlock;
import com.moonligh.caseanalysis.common.ocr.OcrBox;
import com.moonligh.caseanalysis.common.ocr.OcrPage;
import com.moonligh.caseanalysis.common.ocr.OcrStatus;
import com.moonligh.caseanalysis.common.ocr.OcrTable;
import com.moonligh.caseanalysis.common.ocr.RecognitionMetrics;
import com.moonligh.caseanalysis.infra.caseanalysis.CaseAnalysisSessionDocument;
import com.moonligh.caseanalysis.material.AttachmentBindingCommand;
import com.moonligh.caseanalysis.material.AttachmentRef;
import com.moonligh.caseanalysis.material.InMemoryMaterialCatalog;
import com.moonligh.caseanalysis.material.InMemoryOcrArtifactService;
import com.moonligh.caseanalysis.material.MaterialConfirmation;
import com.moonligh.caseanalysis.material.OcrArtifactService;
import com.moonligh.caseanalysis.material.RecognitionOptions;
import com.moonligh.caseanalysis.material.UploadCommand;
import com.moonligh.caseanalysis.material.UploadCompleteCommand;
import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class DualWriteArtifactFacadeTest {

    private InMemoryMaterialCatalog catalog;
    private OcrArtifactService ocr;
    private MaterialSummaryService summary;
    private InMemoryCaseRunScheduler scheduler;
    private DualWriteArtifactFacade facade;

    @BeforeEach
    void setUp() {
        catalog = new InMemoryMaterialCatalog(new InMemoryObjectStorage("artifact-run"));
        ocr = new InMemoryOcrArtifactService(catalog);
        summary = new InMemoryMaterialSummaryService(catalog);
        scheduler = new InMemoryCaseRunScheduler();
        facade = new DualWriteArtifactFacade(ocr, summary, scheduler);
    }

    @Test
    void summaryRerunEnqueuesP02OnlyAndDoesNotRewriteOcr() {
        AttachmentRef contract = upload("采购合同.pdf", "合同正文", "b-contract");
        CaseAnalysisSessionDocument doc = doc("sess-1");
        facade.startOcr(doc, contract.attachmentId());
        facade.startSummary(doc, List.of(contract.attachmentId()));
        int writes = catalog.ocrWriteCount();
        String ocrRevision = ocr.getLatest("sess-1", contract.attachmentId()).revision();

        facade.rerunSummary(doc, List.of(contract.attachmentId()), "user-edit");

        assertEquals(writes, catalog.ocrWriteCount());
        assertEquals(ocrRevision, ocr.getLatest("sess-1", contract.attachmentId()).revision());
        List<CaseNodeRun> runs = scheduler.findBySession("sess-1");
        assertEquals(1, runs.stream().filter(run -> "P01".equals(run.nodeCode())).count());
        assertEquals(2, runs.stream().filter(run -> "P02".equals(run.nodeCode())).count());
        assertEquals("P02", doc.getNodeRuns().get(doc.getNodeRuns().size() - 1).getPromptNode());
    }

    @Test
    void oneAttachmentOcrRerunDoesNotTouchSiblingOcrOrUnrelatedFacts() {
        AttachmentRef contract = upload("采购合同.pdf", "合同正文", "b-contract");
        AttachmentRef acceptance = upload("验收单.pdf", "到货验收合格", "b-accept");
        CaseAnalysisSessionDocument doc = doc("sess-1");
        facade.startOcr(doc, contract.attachmentId());
        facade.startOcr(doc, acceptance.attachmentId());
        facade.startSummary(doc, List.of(contract.attachmentId(), acceptance.attachmentId()));
        String acceptanceOcr = ocr.getLatest("sess-1", acceptance.attachmentId()).revision();

        facade.rerunOcr(doc, contract.attachmentId());

        FactSummaryRevision latest = summary.getLatest("sess-1");
        assertEquals(acceptanceOcr, ocr.getLatest("sess-1", acceptance.attachmentId()).revision());
        assertTrue(latest.facts().stream()
                .filter(fact -> fact.sources().stream().anyMatch(src -> contract.attachmentId().equals(src.attachmentId())))
                .allMatch(fact -> ConfirmedFact.STALE.equals(fact.status())));
        assertTrue(latest.facts().stream()
                .filter(fact -> fact.sources().stream().anyMatch(src -> acceptance.attachmentId().equals(src.attachmentId())))
                .allMatch(fact -> ConfirmedFact.CONFIRMED.equals(fact.status())));
        ConfirmedFact kept = latest.facts().stream()
                .filter(fact -> ConfirmedFact.CONFIRMED.equals(fact.status()))
                .findFirst()
                .orElseThrow();
        assertEquals(acceptance.attachmentId(), latest.locate(kept.sources().get(0).sourceId()).orElseThrow().attachmentId());
        assertEquals(1, latest.locate(kept.sources().get(0).sourceId()).orElseThrow().pageNo());
        assertEquals(1, scheduler.findBySession("sess-1").stream()
                .filter(run -> "P01".equals(run.nodeCode()) && run.targetRef().contains(acceptance.attachmentId()))
                .count());
        assertEquals(2, scheduler.findBySession("sess-1").stream()
                .filter(run -> "P01".equals(run.nodeCode()) && run.targetRef().contains(contract.attachmentId()))
                .count());
    }

    @Test
    void nullSchedulerStillWritesSnapshot() {
        DualWriteArtifactFacade snapshotOnly = new DualWriteArtifactFacade(ocr, summary, null);
        AttachmentRef contract = upload("催款.xlsx", "催款项目信息表", "b-collection");
        CaseAnalysisSessionDocument doc = doc("sess-2");
        String runId = snapshotOnly.startOcr(doc, contract.attachmentId());
        assertEquals("P01", doc.getNodeRuns().get(0).getPromptNode());
        assertEquals(runId, doc.getNodeRuns().get(0).getRunId());
    }

    private static CaseAnalysisSessionDocument doc(String sessionId) {
        CaseAnalysisSessionDocument document = new CaseAnalysisSessionDocument();
        document.setSessionId(sessionId);
        return document;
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
