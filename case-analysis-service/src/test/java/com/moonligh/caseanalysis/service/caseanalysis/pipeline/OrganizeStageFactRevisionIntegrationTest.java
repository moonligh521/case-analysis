package com.moonligh.caseanalysis.service.caseanalysis.pipeline;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.CALLS_REAL_METHODS;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.moonligh.caseanalysis.domain.caseanalysis.enums.CaseAnalysisNextStepAction;
import com.moonligh.caseanalysis.domain.caseanalysis.ledger.CanonicalLedgerAssembler;
import com.moonligh.caseanalysis.domain.caseanalysis.ledger.DomainRulePackRegistry;
import com.moonligh.caseanalysis.domain.caseanalysis.ledger.ElementLedgerCompiler;
import com.moonligh.caseanalysis.domain.caseanalysis.ledger.ElementValidator;
import com.moonligh.caseanalysis.domain.caseanalysis.ledger.PropositionLedgerCompiler;
import com.moonligh.caseanalysis.domain.caseanalysis.model.StandaloneInputPack;
import com.moonligh.caseanalysis.domain.caseanalysis.req.NextStepReq;
import com.moonligh.caseanalysis.infra.caseanalysis.CaseAnalysisSessionDocument;
import com.moonligh.caseanalysis.infra.caseanalysis.CaseAnalysisSessionRepository;
import com.moonligh.caseanalysis.infra.caseanalysis.CaseAnalysisShardRunRepository;
import com.moonligh.caseanalysis.material.CaseMaterialFactSet;
import com.moonligh.caseanalysis.service.caseanalysis.CaseAnalysisNextStepExecution;
import com.moonligh.caseanalysis.service.caseanalysis.CaseAnalysisNextStepService;
import com.moonligh.caseanalysis.service.caseanalysis.CaseAnalysisSessionRevisionService;
import com.moonligh.caseanalysis.service.caseanalysis.CaseAnalysisSupport;
import com.moonligh.caseanalysis.service.caseanalysis.InMemoryCaseAnalysisActionIdempotencyStore;
import com.moonligh.caseanalysis.service.caseanalysis.P03InputViewFactory;
import com.moonligh.caseanalysis.service.caseanalysis.SyncPayloadAssembler;
import com.moonligh.caseanalysis.service.caseanalysis.domain.CaseDomainOrchestrator;
import com.moonligh.caseanalysis.service.caseanalysis.domain.ContractDomainProfile;
import com.moonligh.caseanalysis.service.caseanalysis.enterprise.CaseKnowledgeProjector;
import com.moonligh.caseanalysis.service.caseanalysis.enterprise.ScenarioCapabilityRegistry;
import com.moonligh.caseanalysis.service.caseanalysis.quality.CaseAnalysisPendingCheckService;
import com.moonligh.caseanalysis.service.caseanalysis.quality.FactCompletenessProjector;
import com.moonligh.caseanalysis.service.caseanalysis.quality.P03EvidenceLedgerCompiler;
import com.moonligh.caseanalysis.service.caseanalysis.quality.P03Properties;
import com.moonligh.caseanalysis.service.caseanalysis.quality.P03ReadinessGate;
import com.moonligh.caseanalysis.service.caseanalysis.retrieval.CaseQueryComposer;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

class OrganizeStageFactRevisionIntegrationTest {

    @Test
    void realOrganizeRunPersistsLedgerAtCurrentFactRevisionAndStep2CanEnterP04() {
        ObjectMapper mapper = new ObjectMapper().findAndRegisterModules();
        CaseAnalysisSessionRepository repository = mock(CaseAnalysisSessionRepository.class);
        CaseAnalysisSessionRevisionService revisions = new CaseAnalysisSessionRevisionService();
        CaseAnalysisSupport support = new CaseAnalysisSupport(
                mock(SyncPayloadAssembler.class), mock(CaseQueryComposer.class), revisions);
        Clock clock = Clock.fixed(Instant.parse("2026-09-09T00:00:00Z"), ZoneOffset.UTC);
        CanonicalLedgerAssembler canonical = new CanonicalLedgerAssembler(
                DomainRulePackRegistry.loadDefaults(),
                new PropositionLedgerCompiler(clock),
                new ElementLedgerCompiler(clock),
                new ElementValidator(),
                clock);

        OrganizeStage stage = mock(OrganizeStage.class, CALLS_REAL_METHODS);
        set(stage, "objectMapper", mapper);
        set(stage, "support", support);
        set(stage, "repository", repository);
        set(stage, "caseCauseGate", mock(com.moonligh.caseanalysis.service.caseanalysis.CaseCauseGate.class));
        when(((com.moonligh.caseanalysis.service.caseanalysis.CaseCauseGate)
                ReflectionTestUtils.getField(stage, "caseCauseGate"))
                .normalize(any(), org.mockito.ArgumentMatchers.anyBoolean(), any(), org.mockito.ArgumentMatchers.anyBoolean()))
                .thenAnswer(invocation -> invocation.getArgument(0));
        set(stage, "knowledgeProjector", mock(CaseKnowledgeProjector.class));
        set(stage, "factCompletenessProjector", mock(FactCompletenessProjector.class));
        set(stage, "scenarioCapabilityRegistry", mock(ScenarioCapabilityRegistry.class));
        set(stage, "pendingCheckService", mock(CaseAnalysisPendingCheckService.class));
        set(stage, "canonicalLedgerAssembler", canonical);
        set(stage, "caseDomainOrchestrator", new CaseDomainOrchestrator(List.of(new ContractDomainProfile())));
        set(stage, "p03InputViewFactory", new P03InputViewFactory(mapper));
        P03ReadinessGate readinessGate = mock(P03ReadinessGate.class);
        when(readinessGate.evaluate(any(), any(), any())).thenReturn(
                new P03ReadinessGate.Readiness(true, true, "READY", "ready"));
        set(stage, "p03ReadinessGate", readinessGate);
        P03Properties properties = new P03Properties();
        properties.setV2Enabled(false);
        set(stage, "p03Properties", properties);
        P03EvidenceLedgerCompiler evidenceCompiler = mock(P03EvidenceLedgerCompiler.class);
        when(evidenceCompiler.compile(any())).thenThrow(new IllegalStateException("optional ledger unavailable"));
        set(stage, "evidenceLedgerCompiler", evidenceCompiler);
        CaseAnalysisShardRunRepository shards = mock(CaseAnalysisShardRunRepository.class);
        when(shards.ensureShard(anyString(), anyString(), anyString(), anyInt(), anyInt(), any()))
                .thenReturn("shard-1");
        when(shards.findSucceededShardOutput("shard-1")).thenReturn(
                "{\"plaintiffs\":[\"甲公司\"],\"defendants\":[\"乙公司\"],"
                        + "\"causeOfAction\":\"买卖合同纠纷\","
                        + "\"facts\":[\"[用户陈述] 双方签订买卖合同\",\"[材料:验收单.pdf · p.1] 卖方已经交付设备\"],"
                        + "\"claims\":[\"请求支付货款\"],\"canRunDownstream\":true}");
        set(stage, "shardRunRepository", shards);

        CaseAnalysisSessionDocument doc = CaseAnalysisSessionDocument.builder()
                .sessionId("sid")
                .factRevision(5L)
                .standaloneInputPack(frozenPack())
                .build();
        CaseAnalysisContext context = new CaseAnalysisContext();
        context.setDoc(doc);

        stage.run(context);
        when(repository.findById("sid")).thenReturn(Optional.of(doc));
        when(repository.updateIfVersion(any(), anyInt())).thenReturn(true);
        CaseAnalysisNextStepService next = new CaseAnalysisNextStepService(
                repository,
                revisions,
                new InMemoryCaseAnalysisActionIdempotencyStore(),
                (sessionId, action, actionId, runId) -> new CaseAnalysisNextStepExecution("SUCCEEDED"),
                ignored -> {},
                null,
                null,
                null);
        NextStepReq request = new NextStepReq();
        request.setSessionId("sid");
        request.setAction(CaseAnalysisNextStepAction.STEP2_NEXT);
        request.setExpectedRevision(doc.getFactRevision());
        request.setActionId("step2-after-real-p03");

        assertEquals(String.valueOf(doc.getFactRevision()), doc.getOrganize().getLedgerFactRevision());
        assertFalse(doc.getOrganize().getElements().isEmpty());
        assertEquals("SUCCEEDED", next.nextStep(request).getStatus());
    }

    private static StandaloneInputPack frozenPack() {
        var material = new CaseMaterialFactSet.CaseMaterialFact(
                "mf-1", "PERFORMANCE", "delivery", Map.of("description", "卖方已经交付设备"),
                List.of(new CaseMaterialFactSet.EvidenceRef(
                        "a1", "验收单.pdf", 1, 1, "raw-1", "卖方已经交付设备", "0.96")));
        return new StandaloneInputPack(
                "sid", "input-1", Instant.parse("2026-09-09T00:00:00Z"),
                "双方签订买卖合同，卖方已经交付设备", "合同履行", "原告", "请求支付货款",
                "CASE_READY", List.of(), List.of(material), List.of(), List.of(), List.of(), List.of(), List.of());
    }

    private static void set(Object target, String name, Object value) {
        ReflectionTestUtils.setField(target, name, value);
    }
}
