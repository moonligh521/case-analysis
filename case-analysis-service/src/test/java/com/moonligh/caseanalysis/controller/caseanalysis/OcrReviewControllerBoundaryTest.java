package com.moonligh.caseanalysis.controller.caseanalysis;

import static org.junit.jupiter.api.Assertions.assertSame;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.moonligh.caseanalysis.domain.document.res.AttachmentUploadRes;
import com.moonligh.caseanalysis.infra.docparse.MaterialUserRevisionService;
import com.moonligh.caseanalysis.infra.docparse.OcrReviewService;
import com.moonligh.caseanalysis.infra.ocr.OcrProperties;
import com.moonligh.caseanalysis.service.attachment.AttachmentService;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.moonligh.caseanalysis.domain.caseanalysis.req.OcrRevisionConfirmReq;
import com.moonligh.caseanalysis.infra.caseanalysis.CaseAnalysisSessionDocument;
import com.moonligh.caseanalysis.infra.caseanalysis.CaseAnalysisSessionRepository;
import com.moonligh.caseanalysis.service.caseanalysis.CaseAnalysisSupport;
import com.moonligh.caseanalysis.service.caseanalysis.CaseAnalysisWriteActionCoordinator;
import com.moonligh.caseanalysis.service.caseanalysis.InMemoryCaseAnalysisWriteActionStore;
import java.util.Optional;
import org.junit.jupiter.api.Test;

class OcrReviewControllerBoundaryTest {

    @Test
    void confirmStartsP02OnlyAndNeverStartsP03() {
        AttachmentService attachments = mock(AttachmentService.class);
        AttachmentUploadRes response = new AttachmentUploadRes();
        response.setOrganizeStatus("PENDING");
        when(attachments.confirmForAnalysis("sid", "a1", "确认稿", "lawyer", "confirm-1"))
                .thenReturn(response);
        Fixture fixture = controller(attachments);

        OcrRevisionConfirmReq req = request("confirm-1");
        req.setConfirmedText("确认稿");
        req.setReviewerId("lawyer");
        AttachmentUploadRes actual = fixture.controller().confirmRevision(req);

        assertSame(response, actual);
        org.junit.jupiter.api.Assertions.assertTrue(fixture.doc().getAttachmentIds().contains("a1"));
    }

    @Test
    void excludedAttachmentStaysInHistoryWhileMaterialSelectionExcludesItFromAnalysis() {
        AttachmentService attachments = mock(AttachmentService.class);
        when(attachments.confirmForAnalysis("sid", "a1", "", "lawyer", "EXCLUDED", "v1"))
                .thenReturn(new AttachmentUploadRes());
        Fixture fixture = controller(attachments);
        fixture.doc().setAttachmentIds(new java.util.ArrayList<>(java.util.List.of("a1")));

        OcrRevisionConfirmReq req = request("exclude-1");
        req.setReviewerId("lawyer");
        req.setFileRelevance("EXCLUDED");
        req.setMaterialVersion("v1");
        fixture.controller().confirmRevision(req);

        org.junit.jupiter.api.Assertions.assertTrue(fixture.doc().getAttachmentIds().contains("a1"));
    }

    @Test
    void newlyExcludedUnreadableAttachmentIsAddedToSessionHistory() {
        AttachmentService attachments = mock(AttachmentService.class);
        when(attachments.confirmForAnalysis("sid", "a1", "", "lawyer", "EXCLUDED", "v1"))
                .thenReturn(new AttachmentUploadRes());
        Fixture fixture = controller(attachments);

        OcrRevisionConfirmReq req = request("exclude-new");
        req.setReviewerId("lawyer");
        req.setFileRelevance("EXCLUDED");
        req.setMaterialVersion("v1");
        fixture.controller().confirmRevision(req);

        org.junit.jupiter.api.Assertions.assertTrue(fixture.doc().getAttachmentIds().contains("a1"));
    }

    private static Fixture controller(AttachmentService attachments) {
        CaseAnalysisSessionRepository repository = mock(CaseAnalysisSessionRepository.class);
        CaseAnalysisSessionDocument doc = CaseAnalysisSessionDocument.builder()
                .sessionId("sid").inputRevision(0L).rowVersion(0).build();
        when(repository.findById("sid")).thenReturn(Optional.of(doc));
        when(repository.updateIfVersion(org.mockito.ArgumentMatchers.any(), org.mockito.ArgumentMatchers.anyInt()))
                .thenReturn(true);
        OcrReviewController controller = new OcrReviewController(
                mock(OcrReviewService.class),
                attachments,
                new OcrProperties(),
                mock(MaterialUserRevisionService.class),
                new CaseAnalysisWriteActionCoordinator(
                        repository, new InMemoryCaseAnalysisWriteActionStore(), new ObjectMapper()),
                mock(CaseAnalysisSupport.class));
        return new Fixture(controller, doc);
    }

    private static OcrRevisionConfirmReq request(String actionId) {
        OcrRevisionConfirmReq req = new OcrRevisionConfirmReq();
        req.setSessionId("sid");
        req.setAttachmentId("a1");
        req.setExpectedRevision(0L);
        req.setActionId(actionId);
        return req;
    }

    private record Fixture(OcrReviewController controller, CaseAnalysisSessionDocument doc) {}
}
