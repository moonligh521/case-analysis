package com.moonligh.caseanalysis.service.caseanalysis;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

import com.moonligh.caseanalysis.domain.caseanalysis.model.AttachmentSyncPack;
import com.moonligh.caseanalysis.domain.caseanalysis.req.SyncRunReq;
import com.moonligh.caseanalysis.infra.caseanalysis.CaseAnalysisSyncProperties;
import com.moonligh.caseanalysis.material.MaterialArtifact;
import com.moonligh.caseanalysis.material.MaterialArtifactQuery;
import com.moonligh.caseanalysis.material.MaterialFactQuery;
import com.moonligh.caseanalysis.material.CaseMaterialFactSet;
import com.moonligh.caseanalysis.service.attachment.AttachmentRecord;
import com.moonligh.caseanalysis.service.attachment.AttachmentService;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;

class ConfirmedAttachmentGateMaterialSpiTest {

    @Test
    void materialSpiRejectsUnconfirmedArtifactEvenIfLegacyTextExists() {
        AttachmentService attachments = mock(AttachmentService.class);
        MaterialFactQuery facts = mock(MaterialFactQuery.class);
        MaterialArtifactQuery query = mock(MaterialArtifactQuery.class);
        CaseAnalysisSyncProperties props = new CaseAnalysisSyncProperties();
        props.setMaterialSpiEnabled(true);

        AttachmentRecord record = AttachmentRecord.builder()
                .attachmentId("att-1")
                .fileName("采购合同.pdf")
                .userConfirmedText("确认稿")
                .organizeStatus("OK")
                .organizeVersion("v1")
                .build();
        when(attachments.find("att-1")).thenReturn(Optional.of(record));
        when(facts.coverageStatus("att-1", "v1")).thenReturn("COMPLETE");
        when(query.findLatest("att-1")).thenReturn(Optional.of(artifact("att-1", false)));

        ConfirmedAttachmentGate gate = new ConfirmedAttachmentGate(attachments, facts, props, query);
        IllegalArgumentException ex = assertThrows(IllegalArgumentException.class, () -> gate.validate(req("att-1")));
        assertTrue(ex.getMessage().contains("请先核对并确认"));
    }

    @Test
    void materialSpiAcceptsConfirmedArtifactAndKeepsPageFactChecks() {
        AttachmentService attachments = mock(AttachmentService.class);
        MaterialFactQuery facts = mock(MaterialFactQuery.class);
        MaterialArtifactQuery query = mock(MaterialArtifactQuery.class);
        CaseAnalysisSyncProperties props = new CaseAnalysisSyncProperties();
        props.setMaterialSpiEnabled(true);

        AttachmentRecord record = AttachmentRecord.builder()
                .attachmentId("att-1")
                .fileName("采购合同.pdf")
                .organizeStatus("OK")
                .organizeVersion("v1")
                .build();
        when(attachments.find("att-1")).thenReturn(Optional.of(record));
        when(facts.coverageStatus("att-1", "v1")).thenReturn("COMPLETE");
        when(query.findLatest("att-1")).thenReturn(Optional.of(artifact("att-1", true)));
        when(facts.rebuildCaseFactSet(org.mockito.ArgumentMatchers.eq("sid"), org.mockito.ArgumentMatchers.anyList(), org.mockito.ArgumentMatchers.any()))
                .thenReturn(new CaseMaterialFactSet("set-1", "sid", "v1", "CASE_READY", List.of("PARTY", "AMOUNT", "PAYMENT", "ACCEPTANCE"), List.of(), List.of(), List.of(), List.of()));

        ConfirmedAttachmentGate gate = new ConfirmedAttachmentGate(attachments, facts, props, query);
        assertDoesNotThrow(() -> gate.validate(req("att-1")));
    }

    @Test
    void missingExpectedThemesRemainPendingInsteadOfBlockingP02() {
        AttachmentService attachments = mock(AttachmentService.class);
        MaterialFactQuery facts = mock(MaterialFactQuery.class);
        MaterialArtifactQuery query = mock(MaterialArtifactQuery.class);
        CaseAnalysisSyncProperties props = new CaseAnalysisSyncProperties();
        props.setMaterialSpiEnabled(true);
        AttachmentRecord record = AttachmentRecord.builder()
                .attachmentId("att-1")
                .fileName("采购合同.pdf")
                .organizeStatus("PARTIAL")
                .organizeVersion("v1")
                .build();
        when(attachments.find("att-1")).thenReturn(Optional.of(record));
        when(facts.coverageStatus("att-1", "v1")).thenReturn("PARTIAL_ACCEPTED");
        when(query.findLatest("att-1")).thenReturn(Optional.of(artifact("att-1", true)));
        when(facts.rebuildCaseFactSet(
                        org.mockito.ArgumentMatchers.eq("sid"),
                        org.mockito.ArgumentMatchers.anyList(),
                        org.mockito.ArgumentMatchers.any()))
                .thenReturn(new CaseMaterialFactSet(
                        "set-1", "sid", "v1", "CASE_BLOCKED", List.of("PARTY"),
                        List.of("PAYMENT", "ACCEPTANCE"), List.of("付款凭证待补"), List.of(), List.of()));

        ConfirmedAttachmentGate gate = new ConfirmedAttachmentGate(attachments, facts, props, query);

        assertDoesNotThrow(() -> gate.validate(req("att-1")));
    }

    @Test
    void excludedSelectionSkipsOcrConfirmationAndP02Gates() {
        AttachmentService attachments = mock(AttachmentService.class);
        MaterialFactQuery facts = mock(MaterialFactQuery.class);
        MaterialArtifactQuery query = mock(MaterialArtifactQuery.class);
        when(query.selection("att-1")).thenReturn(
                new com.moonligh.caseanalysis.material.MaterialSelection("EXCLUDED", true, "v2"));
        CaseAnalysisSyncProperties props = new CaseAnalysisSyncProperties();
        props.setMaterialSpiEnabled(true);
        ConfirmedAttachmentGate gate = new ConfirmedAttachmentGate(attachments, facts, props, query);
        SyncRunReq req = req("att-1");

        assertDoesNotThrow(() -> gate.validate(req));

        assertTrue(req.getAttachmentPacks().isEmpty());
        verify(query, never()).findLatest("att-1");
        verify(facts, never()).coverageStatus(
                org.mockito.ArgumentMatchers.any(), org.mockito.ArgumentMatchers.any());
        verify(facts, never()).rebuildCaseFactSet(
                org.mockito.ArgumentMatchers.any(), org.mockito.ArgumentMatchers.anyList(),
                org.mockito.ArgumentMatchers.any());
    }

    private static SyncRunReq req(String attachmentId) {
        AttachmentSyncPack pack = new AttachmentSyncPack();
        pack.setAttachmentId(attachmentId);
        pack.setFileName("采购合同.pdf");
        SyncRunReq req = new SyncRunReq();
        req.setSessionId("sid");
        req.setAttachmentPacks(List.of(pack));
        return req;
    }

    private static MaterialArtifact artifact(String attachmentId, boolean confirmed) {
        return new MaterialArtifact(attachmentId, "ocr:1", null, confirmed, confirmed ? "c1" : null);
    }
}
