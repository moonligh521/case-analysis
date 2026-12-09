package com.moonligh.caseanalysis.service.caseanalysis.quality;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.moonligh.caseanalysis.common.core.storage.InMemoryObjectStorage;
import com.moonligh.caseanalysis.common.ocr.OcrArtifact;
import com.moonligh.caseanalysis.domain.caseanalysis.model.AttachmentSyncPack;
import com.moonligh.caseanalysis.infra.caseanalysis.CaseAnalysisSyncProperties;
import com.moonligh.caseanalysis.infra.docparse.RecognitionResult;
import com.moonligh.caseanalysis.infra.ocr.ContractDispute2OcrBaselineFixture;
import com.moonligh.caseanalysis.infra.ocr.OcrArtifactAssembler;
import com.moonligh.caseanalysis.material.AttachmentBindingCommand;
import com.moonligh.caseanalysis.material.AttachmentRef;
import com.moonligh.caseanalysis.material.InMemoryMaterialCatalog;
import com.moonligh.caseanalysis.material.MaterialConfirmation;
import com.moonligh.caseanalysis.material.RecognitionOptions;
import com.moonligh.caseanalysis.material.UploadCommand;
import com.moonligh.caseanalysis.material.UploadCompleteCommand;
import com.moonligh.caseanalysis.service.attachment.AttachmentService;
import com.moonligh.caseanalysis.service.caseanalysis.MaterialSyncPackResolver;
import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class ContractDispute2P02SourceLedgerParityTest {

    private InMemoryMaterialCatalog catalog;
    private OcrArtifactAssembler assembler;
    private final Map<String, AttachmentSyncPack> packsById = new LinkedHashMap<>();
    private final List<String> attachmentIds = new ArrayList<>();

    @BeforeEach
    void setUp() {
        catalog = new InMemoryMaterialCatalog(new InMemoryObjectStorage("p02"));
        assembler = new OcrArtifactAssembler();
        seed("采购合同.pdf", ContractDispute2OcrBaselineFixture.contract(), contractFacts());
        seed("催款项目信息表.xlsx", ContractDispute2OcrBaselineFixture.collectionSheet(), collectionFacts());
        seed("酒泉验收单.pdf", ContractDispute2OcrBaselineFixture.jiuquanAcceptance(), jiuquanFacts());
        seed("验收单.pdf", ContractDispute2OcrBaselineFixture.arrivalAcceptance(), acceptanceFacts());
        seed("01案情介绍.txt", ContractDispute2OcrBaselineFixture.caseIntro(), introFacts());
    }

    @Test
    void flagOffAndFlagOnProduceTheSameP02SourceLedger() {
        AttachmentService attachments = attachments();
        P02SourceLedger expected = P02SourceLedger.from(new ArrayList<>(packsById.values()), catalog);

        CaseAnalysisSyncProperties off = new CaseAnalysisSyncProperties();
        off.setMaterialSpiEnabled(false);
        MaterialSyncPackResolver oldPath = new MaterialSyncPackResolver(off, attachments, catalog);
        List<AttachmentSyncPack> oldPacks = attachmentIds.stream().map(oldPath::resolve).toList();

        CaseAnalysisSyncProperties on = new CaseAnalysisSyncProperties();
        on.setMaterialSpiEnabled(true);
        on.setMaterialSpiDualRead(true);
        MaterialSyncPackResolver newPath = new MaterialSyncPackResolver(on, attachments, catalog);
        List<AttachmentSyncPack> newPacks = attachmentIds.stream().map(newPath::resolve).toList();

        assertEquals(5, expected.attachmentCount());
        assertEquals(List.of("3.1", "3.2", "3.3", "3.4"), expected.paymentPhases());
        assertEquals(expected, P02SourceLedger.from(oldPacks, catalog));
        assertEquals(expected, P02SourceLedger.from(newPacks, catalog));
        assertTrue(newPacks.stream().allMatch(pack -> pack.getOcrArtifactRevision() != null
                && !pack.getOcrArtifactRevision().isBlank()));
        assertTrue(oldPacks.stream().allMatch(pack -> pack.getOcrArtifactRevision() == null
                || pack.getOcrArtifactRevision().isBlank()));
    }

    @Test
    void p02RerunDoesNotTriggerP01() {
        int afterSeed = catalog.ocrWriteCount();
        CaseAnalysisSyncProperties on = new CaseAnalysisSyncProperties();
        on.setMaterialSpiEnabled(true);
        MaterialSyncPackResolver resolver = new MaterialSyncPackResolver(on, attachments(), catalog);

        attachmentIds.forEach(resolver::resolve);
        attachmentIds.forEach(resolver::resolve);

        assertEquals(afterSeed, catalog.ocrWriteCount());
        assertEquals(5, afterSeed);
    }

    @Test
    void materialSpiRejectsUnconfirmedRevision() {
        String id = attachmentIds.get(0);
        InMemoryMaterialCatalog unconfirmed = new InMemoryMaterialCatalog(new InMemoryObjectStorage("unconfirmed"));
        AttachmentRef ref = upload(unconfirmed, "采购合同.pdf", "合同");
        OcrArtifact ocr = assembler.fromRecognition(ref.attachmentId(), "", ContractDispute2OcrBaselineFixture.contract());
        unconfirmed.recognize(ref.attachmentId(), RecognitionOptions.cached(ocr));

        CaseAnalysisSyncProperties on = new CaseAnalysisSyncProperties();
        on.setMaterialSpiEnabled(true);
        AttachmentService attachments = mock(AttachmentService.class);
        when(attachments.rebuildSyncPack(anyString())).thenReturn(packsById.get(id));
        MaterialSyncPackResolver resolver = new MaterialSyncPackResolver(on, attachments, unconfirmed);

        IllegalArgumentException ex = assertThrows(IllegalArgumentException.class, () -> resolver.resolve(ref.attachmentId()));
        assertTrue(ex.getMessage().contains("请先核对并确认"));
    }

    private AttachmentService attachments() {
        AttachmentService attachments = mock(AttachmentService.class);
        when(attachments.rebuildSyncPack(anyString())).thenAnswer(inv -> copy(packsById.get(inv.getArgument(0))));
        return attachments;
    }

    private void seed(String fileName, RecognitionResult recognition, String factPackJson) {
        AttachmentRef ref = upload(catalog, fileName, fileName);
        OcrArtifact ocr = assembler.fromRecognition(ref.attachmentId(), "", recognition);
        catalog.recognize(ref.attachmentId(), RecognitionOptions.cached(ocr));
        catalog.bind(new AttachmentBindingCommand(ref.attachmentId(), "CASE_ANALYSIS", "session-ht2"));
        catalog.confirm(ref.attachmentId(), MaterialConfirmation.of("确认稿-" + fileName, "lawyer", "confirm:" + fileName));
        AttachmentSyncPack pack = new AttachmentSyncPack();
        pack.setAttachmentId(ref.attachmentId());
        pack.setFileName(fileName);
        pack.setFactPackJson(factPackJson.replace("ID", ref.attachmentId()));
        pack.setMaterialCardStatus("COMPLETE");
        pack.setQuality("OK");
        pack.setSource("PAGE_FACTS");
        packsById.put(ref.attachmentId(), pack);
        attachmentIds.add(ref.attachmentId());
    }

    private static AttachmentRef upload(InMemoryMaterialCatalog catalog, String fileName, String body) {
        byte[] bytes = body.getBytes(StandardCharsets.UTF_8);
        AttachmentRef initiated = catalog.initiateUpload(new UploadCommand(fileName, "application/pdf", bytes.length, null));
        return catalog.completeUpload(
                initiated.attachmentId(),
                UploadCompleteCommand.of(new ByteArrayInputStream(bytes), bytes.length, "application/pdf", null));
    }

    private static AttachmentSyncPack copy(AttachmentSyncPack source) {
        AttachmentSyncPack pack = new AttachmentSyncPack();
        pack.setAttachmentId(source.getAttachmentId());
        pack.setFileName(source.getFileName());
        pack.setFactPackJson(source.getFactPackJson());
        pack.setMaterialCardStatus(source.getMaterialCardStatus());
        pack.setQuality(source.getQuality());
        pack.setSource(source.getSource());
        return pack;
    }

    private static String contractFacts() {
        return """
                {"attachmentId":"ID","facts":[
                 {"factId":"fact-31","type":"PAYMENT","pageFrom":3,"payload":{"phase":"3.1"}},
                 {"factId":"fact-32","type":"PAYMENT","pageFrom":3,"payload":{"phase":"3.2"}},
                 {"factId":"fact-33","type":"PAYMENT","pageFrom":3,"payload":{"phase":"3.3"}},
                 {"factId":"fact-34","type":"PAYMENT","pageFrom":3,"pageTo":4,"payload":{"phase":"3.4"}}
                ]}
                """;
    }

    private static String collectionFacts() {
        return """
                {"attachmentId":"ID","facts":[{"factId":"fact-arrears","type":"AMOUNT","pageFrom":1}]}
                """;
    }

    private static String jiuquanFacts() {
        return """
                {"attachmentId":"ID","facts":[{"factId":"fact-jiuquan","type":"ACCEPTANCE","pageFrom":1,"pageTo":2}]}
                """;
    }

    private static String acceptanceFacts() {
        return """
                {"attachmentId":"ID","facts":[{"factId":"fact-arrival","type":"ACCEPTANCE","pageFrom":1}]}
                """;
    }

    private static String introFacts() {
        return """
                {"attachmentId":"ID","facts":[{"factId":"fact-intro","type":"CLAIM","pageFrom":1}]}
                """;
    }
}
