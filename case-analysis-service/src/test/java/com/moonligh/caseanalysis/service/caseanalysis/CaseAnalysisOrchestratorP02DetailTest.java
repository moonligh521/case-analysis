package com.moonligh.caseanalysis.service.caseanalysis;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.when;

import com.moonligh.caseanalysis.domain.caseanalysis.enterprise.CaseKnowledgeGraph;
import com.moonligh.caseanalysis.domain.caseanalysis.enterprise.EvidenceFact;
import com.moonligh.caseanalysis.domain.caseanalysis.enums.CaseAnalysisStatusEnum;
import com.moonligh.caseanalysis.domain.caseanalysis.enums.CaseAnalysisStepEnum;
import com.moonligh.caseanalysis.domain.caseanalysis.model.CaseOrganizeSnapshot;
import com.moonligh.caseanalysis.domain.caseanalysis.model.FactItem;
import com.moonligh.caseanalysis.domain.caseanalysis.model.StandaloneInputPack;
import com.moonligh.caseanalysis.domain.caseanalysis.res.SessionDetailRes;
import com.moonligh.caseanalysis.infra.caeval.CaseAnalysisEvalReporter;
import com.moonligh.caseanalysis.infra.caseanalysis.CaseAnalysisSessionDocument;
import com.moonligh.caseanalysis.infra.caseanalysis.CaseAnalysisSessionRepository;
import com.moonligh.caseanalysis.infra.caseanalysis.CaseAnalysisSyncProperties;
import com.moonligh.caseanalysis.infra.export.DocxExportPort;
import com.moonligh.caseanalysis.infra.llmusage.CaseAnalysisSessionUsageSummary;
import com.moonligh.caseanalysis.infra.pkulaw.PkuLawProperties;
import com.moonligh.caseanalysis.material.CaseMaterialFactSet;
import com.moonligh.caseanalysis.material.MaterialFactQuery;
import com.moonligh.caseanalysis.service.attachment.AttachmentService;
import com.moonligh.caseanalysis.service.caseanalysis.enterprise.CaseKnowledgeProjector;
import com.moonligh.caseanalysis.service.caseanalysis.enterprise.ScenarioCapabilityRegistry;
import com.moonligh.caseanalysis.service.caseanalysis.pipeline.CaseAnalysisResultComposite;
import com.moonligh.caseanalysis.service.caseanalysis.pipeline.CaseAnalysisStageRunner;
import com.moonligh.caseanalysis.service.caseanalysis.pipeline.DisputeStage;
import com.moonligh.caseanalysis.service.caseanalysis.quality.CaseAnalysisRepairJobService;
import com.moonligh.caseanalysis.service.caseanalysis.retrieval.CaseQueryComposer;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ExecutorService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.test.util.ReflectionTestUtils;

@ExtendWith(MockitoExtension.class)
class CaseAnalysisOrchestratorP02DetailTest {

    @Mock
    private CaseAnalysisSessionRepository repository;
    @Mock
    private CaseCauseGate caseCauseGate;
    @Mock
    private CaseAnalysisStageRunner stageRunner;
    @Mock
    private DisputeStage disputeStage;
    @Mock
    private CaseAnalysisResultComposite resultComposite;
    @Mock
    private CaseAnalysisEvalReporter evalReporter;
    @Mock
    private DocxExportPort exportStorageService;
    @Mock
    private CaseAnalysisSessionUsageSummary usageSummary;
    @Mock
    private ExecutorService stageAsyncExecutor;
    @Mock
    private CaseKnowledgeProjector knowledgeProjector;
    @Mock
    private ScenarioCapabilityRegistry scenarioCapabilityRegistry;
    @Mock
    private AttachmentService attachmentService;
    @Mock
    private CaseAnalysisRepairJobService repairJobService;
    @Mock
    private MaterialFactQuery materialFactQuery;

    private CaseAnalysisOrchestratorImpl orchestrator;

    @BeforeEach
    void setUp() {
        org.mockito.Mockito.lenient().when(repairJobService.findActive(org.mockito.ArgumentMatchers.any()))
                .thenReturn(null);
        orchestrator = new CaseAnalysisOrchestratorImpl(
                repository,
                caseCauseGate,
                new CaseAnalysisSupport(
                        new SyncPayloadAssembler(new CaseAnalysisSyncProperties()),
                        new CaseQueryComposer(new PkuLawProperties())),
                stageRunner,
                disputeStage,
                resultComposite,
                evalReporter,
                exportStorageService,
                usageSummary,
                stageAsyncExecutor,
                knowledgeProjector,
                scenarioCapabilityRegistry,
                attachmentService,
                repairJobService);
        ReflectionTestUtils.setField(orchestrator, "materialFactQuery", materialFactQuery);
    }

    @Test
    void detailProjectsLiveP02FactsAfterConfirmBeforeOrganize() {
        CaseAnalysisSessionDocument doc = CaseAnalysisSessionDocument.builder()
                .sessionId("sid")
                .step(CaseAnalysisStepEnum.SYNC.getCode())
                .status(CaseAnalysisStatusEnum.READY.getCode())
                .build();
        when(repository.findById("sid")).thenReturn(Optional.of(doc));
        when(materialFactQuery.findLatestCaseFactSet("sid")).thenReturn(liveSet(
                "CASE_READY",
                List.of(materialFact("cf-live-1", "raw-live-1", 2, 3, "设备已交付", "采购合同.pdf")),
                List.of(),
                List.of(),
                List.of()));

        SessionDetailRes detail = orchestrator.detail("sid");

        assertEquals("CASE_READY", detail.getP02Readiness());
        assertEquals(1, detail.getMaterialFacts().size());
        CaseMaterialFactSet.CaseMaterialFact fact = detail.getMaterialFacts().get(0);
        assertEquals("cf-live-1", fact.caseFactId());
        CaseMaterialFactSet.EvidenceRef ref = fact.evidenceRefs().get(0);
        assertEquals("raw-live-1", ref.factId());
        assertEquals(2, ref.pageFrom());
        assertEquals(3, ref.pageTo());
        assertEquals("设备已交付", ref.quote());
        assertEquals("采购合同.pdf", ref.fileName());
        assertTrue(detail.getMaterialConflicts().isEmpty());
        assertNotNull(detail.getMissingThemes());
        assertNotNull(detail.getP02Warnings());
    }

    @Test
    void detailKeepsEmptyP02ListsWhenFactSetMissing() {
        CaseAnalysisSessionDocument doc = CaseAnalysisSessionDocument.builder()
                .sessionId("sid")
                .step(CaseAnalysisStepEnum.SYNC.getCode())
                .status(CaseAnalysisStatusEnum.READY.getCode())
                .build();
        when(repository.findById("sid")).thenReturn(Optional.of(doc));
        when(materialFactQuery.findLatestCaseFactSet("sid")).thenReturn(null);

        SessionDetailRes detail = orchestrator.detail("sid");

        assertNotNull(detail.getP02Readiness());
        assertFalse(detail.getP02Readiness().isBlank());
        assertNotNull(detail.getMaterialFacts());
        assertTrue(detail.getMaterialFacts().isEmpty());
        assertNotNull(detail.getMaterialConflicts());
        assertTrue(detail.getMaterialConflicts().isEmpty());
        assertNotNull(detail.getMissingThemes());
        assertTrue(detail.getMissingThemes().isEmpty());
        assertNotNull(detail.getP02Warnings());
        assertTrue(detail.getP02Warnings().isEmpty());
    }

    @Test
    void detailKeepsP02FieldsAfterP03AndIgnoresKnowledgeGraph() {
        EvidenceFact kgFact = new EvidenceFact();
        kgFact.setCaseFactId("CF-p03");
        kgFact.setProposition("P03 梳理命题：付款义务到期");
        CaseKnowledgeGraph graph = new CaseKnowledgeGraph();
        graph.setFacts(List.of(kgFact));
        FactItem ledger = new FactItem();
        ledger.setFactId("ledger-1");
        ledger.setStatement("账本陈述：价款已支付");
        CaseOrganizeSnapshot organize = new CaseOrganizeSnapshot();
        organize.setCauseOfAction("买卖合同纠纷");
        CaseAnalysisSessionDocument doc = CaseAnalysisSessionDocument.builder()
                .sessionId("sid")
                .step(CaseAnalysisStepEnum.ORGANIZE.getCode())
                .status(CaseAnalysisStatusEnum.READY.getCode())
                .organize(organize)
                .knowledgeGraph(graph)
                .factLedger(List.of(ledger))
                .build();
        when(repository.findById("sid")).thenReturn(Optional.of(doc));
        when(materialFactQuery.findLatestCaseFactSet("sid")).thenReturn(liveSet(
                "CASE_READY",
                List.of(materialFact("cf-p02", "raw-p02", 3, 3, "第三条 价款为100万元", "合同.pdf")),
                List.of(new CaseMaterialFactSet.CaseMaterialConflict(
                        "AMOUNT", "price", List.of("raw-p02", "raw-other"), "金额不一致")),
                List.of("PAYMENT"),
                List.of("付款凭证待补")));

        SessionDetailRes detail = orchestrator.detail("sid");

        assertEquals("CASE_READY", detail.getP02Readiness());
        assertEquals("cf-p02", detail.getMaterialFacts().get(0).caseFactId());
        assertEquals("第三条 价款为100万元", detail.getMaterialFacts().get(0).evidenceRefs().get(0).quote());
        assertEquals("金额不一致", detail.getMaterialConflicts().get(0).reason());
        assertEquals(List.of("raw-p02", "raw-other"), detail.getMaterialConflicts().get(0).factIds());
        assertEquals(List.of("PAYMENT"), detail.getMissingThemes());
        assertEquals(List.of("付款凭证待补"), detail.getP02Warnings());
        assertFalse(detail.getMaterialFacts().get(0).caseFactId().equals("CF-p03"));
        assertFalse(detail.getMaterialFacts().stream().anyMatch(fact ->
                fact.evidenceRefs().stream().anyMatch(ref ->
                        "P03 梳理命题：付款义务到期".equals(ref.quote())
                                || "账本陈述：价款已支付".equals(ref.quote()))));
    }

    @Test
    void detailPrefersFrozenPackOverLaterLiveFactSet() {
        CaseMaterialFactSet.CaseMaterialFact packFact =
                materialFact("cf-pack", "raw-pack", 1, 1, "冻结引文：设备已验收", "验收单.pdf");
        CaseMaterialFactSet.CaseMaterialConflict packConflict =
                new CaseMaterialFactSet.CaseMaterialConflict(
                        "EVENT", "acceptance", List.of("raw-pack"), "冻结冲突");
        StandaloneInputPack pack = new StandaloneInputPack(
                "sid",
                "1",
                Instant.parse("2026-09-09T00:00:00Z"),
                "摘要",
                "焦点",
                "原告",
                "目标",
                "CASE_READY",
                List.of(),
                List.of(packFact),
                List.of(packConflict),
                List.of("PACK_THEME"),
                List.of("pack-warning"),
                List.of(),
                List.of());
        CaseAnalysisSessionDocument doc = CaseAnalysisSessionDocument.builder()
                .sessionId("sid")
                .step(CaseAnalysisStepEnum.ORGANIZE.getCode())
                .status(CaseAnalysisStatusEnum.READY.getCode())
                .standaloneInputPack(pack)
                .build();
        when(repository.findById("sid")).thenReturn(Optional.of(doc));
        org.mockito.Mockito.lenient().when(materialFactQuery.findLatestCaseFactSet("sid")).thenReturn(liveSet(
                "PARTIAL",
                List.of(materialFact("cf-live-mutated", "raw-live", 9, 9, "后来被改写的 live 引文", "合同.pdf")),
                List.of(),
                List.of("LIVE_THEME"),
                List.of("live-warning")));

        SessionDetailRes detail = orchestrator.detail("sid");

        assertEquals("CASE_READY", detail.getP02Readiness());
        assertEquals("cf-pack", detail.getMaterialFacts().get(0).caseFactId());
        assertEquals("冻结引文：设备已验收", detail.getMaterialFacts().get(0).evidenceRefs().get(0).quote());
        assertEquals("冻结冲突", detail.getMaterialConflicts().get(0).reason());
        assertEquals(List.of("PACK_THEME"), detail.getMissingThemes());
        assertEquals(List.of("pack-warning"), detail.getP02Warnings());
        assertFalse(detail.getMaterialFacts().stream().anyMatch(fact -> "cf-live-mutated".equals(fact.caseFactId())));
    }

    @Test
    void detailSerializesP02FieldsWithExactJsonNames() throws Exception {
        CaseAnalysisSessionDocument doc = CaseAnalysisSessionDocument.builder()
                .sessionId("sid")
                .step(CaseAnalysisStepEnum.SYNC.getCode())
                .status(CaseAnalysisStatusEnum.READY.getCode())
                .build();
        when(repository.findById("sid")).thenReturn(Optional.of(doc));
        when(materialFactQuery.findLatestCaseFactSet("sid")).thenReturn(liveSet(
                "CASE_READY",
                List.of(materialFact("cf-json", "raw-json", 1, 1, "引文", "合同.pdf")),
                List.of(),
                List.of("PAYMENT"),
                List.of("warn")));

        SessionDetailRes detail = orchestrator.detail("sid");
        String json = new com.fasterxml.jackson.databind.ObjectMapper()
                .findAndRegisterModules()
                .writeValueAsString(detail);

        assertTrue(json.contains("\"p02Readiness\":\"CASE_READY\""));
        assertTrue(json.contains("\"materialFacts\""));
        assertTrue(json.contains("\"materialConflicts\""));
        assertTrue(json.contains("\"missingThemes\""));
        assertTrue(json.contains("\"p02Warnings\""));
        assertTrue(json.contains("\"caseFactId\":\"cf-json\""));
        assertTrue(json.contains("\"factId\":\"raw-json\""));
        assertTrue(json.contains("\"quote\":\"引文\""));
        assertFalse(json.contains("\"P02Readiness\""));
    }

    private static CaseMaterialFactSet liveSet(
            String readiness,
            List<CaseMaterialFactSet.CaseMaterialFact> facts,
            List<CaseMaterialFactSet.CaseMaterialConflict> conflicts,
            List<String> missingThemes,
            List<String> warnings) {
        return new CaseMaterialFactSet(
                "set-1", "sid", "v1", readiness, List.of(), missingThemes, warnings, facts, conflicts);
    }

    private static CaseMaterialFactSet.CaseMaterialFact materialFact(
            String caseFactId, String factId, int pageFrom, int pageTo, String quote, String fileName) {
        return new CaseMaterialFactSet.CaseMaterialFact(
                caseFactId,
                "EVENT",
                "event",
                Map.of("description", quote),
                List.of(new CaseMaterialFactSet.EvidenceRef(
                        "att-1", fileName, pageFrom, pageTo, factId, quote, "HIGH")));
    }
}
