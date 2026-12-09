package com.moonligh.caseanalysis.service.caseanalysis;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.CALLS_REAL_METHODS;

import com.moonligh.caseanalysis.domain.caseanalysis.enums.CaseAnalysisStepEnum;
import com.moonligh.caseanalysis.domain.caseanalysis.model.MaterialArtifactEntry;
import com.moonligh.caseanalysis.domain.caseanalysis.model.StandaloneInputPack;
import com.moonligh.caseanalysis.domain.caseanalysis.req.SyncRunReq;
import com.moonligh.caseanalysis.infra.caseanalysis.CaseAnalysisSessionDocument;
import com.moonligh.caseanalysis.infra.caseanalysis.CaseAnalysisSessionRepository;
import com.moonligh.caseanalysis.service.caseanalysis.pipeline.CaseAnalysisContext;
import com.moonligh.caseanalysis.service.caseanalysis.pipeline.SyncStage;
import java.util.Arrays;
import java.time.Instant;
import java.util.List;
import org.junit.jupiter.api.Test;

class P01P02BoundaryTest {

    @Test
    void p02SyncStaysOnStepOneDoesNotCreateP03OrAdvanceRevisionByItself() {
        CaseAnalysisSupport support = mock(CaseAnalysisSupport.class);
        CaseAnalysisSessionRepository repository = mock(CaseAnalysisSessionRepository.class);
        SyncStage stage = new SyncStage(support, repository);
        CaseAnalysisSessionDocument doc = CaseAnalysisSessionDocument.builder()
                .sessionId("sid")
                .inputRevision(4L)
                .build();
        SyncRunReq req = new SyncRunReq();
        req.setSessionId("sid");
        req.setSummary("甲公司请求乙公司支付货款");
        req.setAnalysisFocus("付款责任");
        CaseAnalysisContext context = new CaseAnalysisContext();
        context.setDoc(doc);
        context.setSyncReq(req);

        stage.run(context);

        assertEquals(CaseAnalysisStepEnum.SYNC.getCode(), doc.getStep());
        assertNull(doc.getOrganize());
        assertEquals(4L, doc.getInputRevision());
    }

    @Test
    void standaloneBoundaryExposesMaterialViewsButNoOcrOrDocparseTypes() {
        assertTrue(Arrays.stream(MaterialArtifactEntry.class.getRecordComponents())
                .flatMap(component -> component.getGenericType().getTypeName().lines())
                .noneMatch(name -> name.contains("common.ocr") || name.contains("infra.docparse")));
    }

    @Test
    void p01PageQualityAloneDoesNotProduceSupportedMaterialFacts() {
        var confirmation = new com.moonligh.caseanalysis.service.p01p02.MaterialConfirmationService();
        confirmation.replacePageQualities("a1", List.of(
                com.moonligh.caseanalysis.service.p01p02.MaterialPageQuality.of(
                        "a1", 1, com.moonligh.caseanalysis.service.p01p02.PageUsability.READABLE,
                        0.9, 0.9, List.of(), 1, "P2", "hash")));

        assertTrue(confirmation.confirmMaterialFacts("a1", "v1", List.of("none"), "lawyer").isEmpty());
    }

    @Test
    void p03ProjectionRemainsFrozenAfterEditableSyncChanges() {
        var pack = new StandaloneInputPack(
                "sid", "4", Instant.now(), "冻结事件", "付款责任", "原告", "请求付款",
                "CASE_READY", List.of(), List.of(), List.of(), List.of(), List.of(), List.of(), List.of(),
                "冻结法院", "冻结法官");
        var editable = new com.moonligh.caseanalysis.domain.caseanalysis.model.CaseSyncSnapshot();
        editable.setSummary("后来修改");
        var doc = CaseAnalysisSessionDocument.builder()
                .sessionId("sid").sync(editable).standaloneInputPack(pack).build();

        var frozen = new P03InputViewFactory(new com.fasterxml.jackson.databind.ObjectMapper()).create(doc);
        editable.setSummary("再次修改");

        assertEquals("冻结事件", frozen.getSummary());
        assertEquals("付款责任", frozen.getAnalysisFocus());
        assertEquals("原告", frozen.getOurRole());
    }

    @Test
    void organizeStagePreparesFrozenInputWithoutMutatingDocumentSync() {
        var pack = new StandaloneInputPack(
                "sid", "4", Instant.now(), "冻结事件", "付款责任", "原告", "请求付款",
                "CASE_READY", List.of(), List.of(), List.of(), List.of(), List.of(), List.of(), List.of(),
                "冻结法院", "冻结法官");
        var original = new com.moonligh.caseanalysis.domain.caseanalysis.model.CaseSyncSnapshot();
        original.setCourt("北京互联网法院");
        CaseAnalysisSessionDocument doc = CaseAnalysisSessionDocument.builder()
                .sessionId("sid")
                .sync(original)
                .standaloneInputPack(pack)
                .build();
        var stage = mock(
                com.moonligh.caseanalysis.service.caseanalysis.pipeline.OrganizeStage.class,
                CALLS_REAL_METHODS);
        org.springframework.test.util.ReflectionTestUtils.setField(
                stage, "p03InputViewFactory",
                new P03InputViewFactory(new com.fasterxml.jackson.databind.ObjectMapper()));

        var input = stage.prepareInput(doc);

        assertSame(original, doc.getSync());
        assertEquals("冻结事件", input.getSummary());
        assertEquals("冻结法院", input.getCourt());
    }
}
