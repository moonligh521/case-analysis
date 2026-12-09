package com.moonligh.caseanalysis.service.caseanalysis.pipeline;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.atLeastOnce;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.moonligh.caseanalysis.domain.caseanalysis.enums.CaseAnalysisResultTabEnum;
import com.moonligh.caseanalysis.domain.caseanalysis.ledger.AuthorityRef;
import com.moonligh.caseanalysis.domain.caseanalysis.model.CaseDisputeItem;
import com.moonligh.caseanalysis.infra.caseanalysis.CaseAnalysisClosureProperties;
import com.moonligh.caseanalysis.infra.caseanalysis.CaseAnalysisSessionDocument;
import com.moonligh.caseanalysis.infra.caseanalysis.CaseAnalysisSessionRepository;
import com.moonligh.caseanalysis.infra.caprompt.CaseAnalysisPromptCatalog;
import com.moonligh.caseanalysis.infra.pkulaw.PkuLawProperties;
import com.moonligh.caseanalysis.infra.rag.DualPathLegalRagService;
import com.moonligh.caseanalysis.service.caseanalysis.CaseAnalysisCitationGate;
import com.moonligh.caseanalysis.service.caseanalysis.CaseAnalysisSupport;
import com.moonligh.caseanalysis.service.caseanalysis.agent.QualityGuardAgent;
import com.moonligh.caseanalysis.service.caseanalysis.context.CaseContextCompiler;
import com.moonligh.caseanalysis.service.caseanalysis.contract.CaseAnalysisLlmJsonGate;
import com.moonligh.caseanalysis.service.caseanalysis.contract.CaseAnalysisSchemaValidator;
import com.moonligh.caseanalysis.service.caseanalysis.pipeline.result.ResultTabHandler;
import com.moonligh.caseanalysis.service.caseanalysis.projection.EvidenceMatrixProjectorTest;
import com.moonligh.caseanalysis.service.caseanalysis.projection.ResultProjectionOrchestrator;
import com.moonligh.caseanalysis.service.caseanalysis.projection.ResultProjectionTab;
import com.moonligh.caseanalysis.service.caseanalysis.quality.*;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

class CaseAnalysisResultCompositeProjectionIntegrationTest {

    @Test
    void fullCompositeRunPersistsUnchangedP07P08P10ProjectionWithoutRawOrganize() throws Exception {
        ObjectMapper mapper = new ObjectMapper().findAndRegisterModules();
        CaseAnalysisSessionDocument expectedDoc = preparedDocument();
        expectedDoc.setEvidenceSnapshot(null);
        new EvidenceSnapshotProjector().refresh(expectedDoc, List.of(), List.of());
        CaseAnalysisContext expectedContext = new CaseAnalysisContext();
        expectedContext.setDoc(expectedDoc);
        new ResultProjectionOrchestrator().projectAll(expectedContext);
        new ResultStructureCanonicalizer().canonicalize(expectedContext.getResults());
        new EvidenceBlockCanonicalizer().canonicalize(expectedContext.getResults());

        CaseAnalysisSessionDocument doc = preparedDocument();
        doc.setEvidenceSnapshot(null);
        ResultProjectionOrchestrator orchestrator = new ResultProjectionOrchestrator();
        List<ResultTabHandler> handlers = List.of(
                handler(CaseAnalysisResultTabEnum.JUDGMENT, ResultProjectionTab.P06, orchestrator),
                handler(CaseAnalysisResultTabEnum.LAW, ResultProjectionTab.P07, orchestrator),
                handler(CaseAnalysisResultTabEnum.OPINION, ResultProjectionTab.P08, orchestrator),
                handler(CaseAnalysisResultTabEnum.EVIDENCE, ResultProjectionTab.P09, orchestrator),
                handler(CaseAnalysisResultTabEnum.EXTEND, ResultProjectionTab.P10, orchestrator));

        DualPathLegalRagService rag = mock(DualPathLegalRagService.class);
        when(rag.searchStatutesDual(anyString(), anyList())).thenReturn(List.of());
        when(rag.searchCasesDual(anyString(), anyList(), any())).thenReturn(List.of());
        CaseAnalysisSupport support = mock(CaseAnalysisSupport.class);
        when(support.buildRagPrimary(any())).thenReturn("law");
        when(support.buildSimilarCasePrimary(any())).thenReturn("case");
        when(support.buildStatuteIssueQueries(any())).thenReturn(List.of("law"));
        when(support.buildSimilarCaseIssueQueries(any())).thenReturn(List.of("case"));
        QualityGuardAgent guardAgent = mock(QualityGuardAgent.class);
        when(guardAgent.run(anyString(), any(), any()))
                .thenThrow(new IllegalStateException("P11 schema runtime boom"));
        CaseAnalysisSessionRepository repository = mock(CaseAnalysisSessionRepository.class);
        CaseAnalysisPromptCatalog prompts = mock(CaseAnalysisPromptCatalog.class);
        when(prompts.outputSchema(anyString(), any(), any())).thenReturn(Map.of());
        CaseAnalysisClosureProperties closure = new CaseAnalysisClosureProperties();
        closure.setResultRevisionEnabled(false);
        closure.setRepairJobEnabled(false);
        PkuLawProperties pku = new PkuLawProperties();
        pku.setReuseDisputeRetrieval(false);
        pku.setJudgmentSampleRetrievalEnabled(false);
        ExecutorService executor = Executors.newFixedThreadPool(5);
        try {
            CaseAnalysisResultComposite composite = new CaseAnalysisResultComposite(
                    rag,
                    mock(CaseAnalysisCitationGate.class),
                    support,
                    handlers,
                    guardAgent,
                    mapper,
                    repository,
                    prompts,
                    new GuardResultMerger(),
                    mock(EvidenceAttachmentGate.class),
                    new EvidenceBlockCanonicalizer(),
                    mock(DisclaimerAndWordingGate.class),
                    mock(GuardIssueNormalizer.class),
                    mock(LockedFactsConsistencyGate.class),
                    mock(com.moonligh.caseanalysis.service.caseanalysis.retrieval.JudgmentSampleRetrievalService.class),
                    executor,
                    mock(com.moonligh.caseanalysis.infra.llmusage.CaseAnalysisSessionUsageSummary.class),
                    new CaseAnalysisLlmJsonGate(mapper, mock(CaseAnalysisSchemaValidator.class)),
                    new P11UpstreamRepairPolicy(mock(QualityIssueClassifier.class)),
                    mock(P11UpstreamRepairWorker.class),
                    new CaseContextCompiler(mapper),
                    mock(ToolEvidenceConsistencyGate.class),
                    mock(com.moonligh.caseanalysis.service.caseanalysis.evidence.EvidenceResolverRegistry.class),
                    mock(com.moonligh.caseanalysis.material.MaterialFactQuery.class),
                    mock(CitationExactHitGate.class),
                    new MinimumDeliverableGate(new OpinionFallback(), new ExtendFallback()),
                    new ResultStructureCanonicalizer(),
                    mock(PartyNameConsistencyGate.class),
                    mock(AttachmentCoverageGate.class),
                    mock(SourceIdBackfiller.class),
                    closure,
                    null,
                    null,
                    pku,
                    new PaymentPlanConsistencyGate());
            ReflectionTestUtils.setField(composite, "resultProjectionOrchestrator", orchestrator);
            ReflectionTestUtils.setField(composite, "evidenceSnapshotProjector", new EvidenceSnapshotProjector());
            P11SafetyProperties p11Properties = new P11SafetyProperties();
            p11Properties.setSafetyGateEnabled(true);
            p11Properties.setBlockModelAuditOnCriticalPath(false);
            ReflectionTestUtils.setField(composite, "p11SafetyGate", new P11SafetyGate(
                    p11Properties,
                    new com.moonligh.caseanalysis.infra.caseanalysis.InMemoryCaseAnalysisQualityReportRepository(),
                    new P11UpstreamRepairPolicy(new QualityIssueClassifier()),
                    new PublishEligibilityPolicy(),
                    com.moonligh.caseanalysis.service.caseanalysis.quality.p11.DeterministicP11Audit.standard()));
            CaseAnalysisContext context = new CaseAnalysisContext();
            context.setSessionId(doc.getSessionId());
            context.setDoc(doc);

            composite.run(context);

            assertEquals(expectedContext.getResults().getLawApply(), doc.getResults().getLawApply());
            assertEquals(expectedContext.getResults().getOpinion(), doc.getResults().getOpinion());
            assertEquals(expectedContext.getResults().getExtend(), doc.getResults().getExtend());
            assertFalse(mapper.writeValueAsString(doc.getResults()).contains("RAW_ORGANIZE_FULL_TEXT"));
            assertEquals("7", doc.getResultProjectionRevision());
            assertEquals("3", doc.getEvidenceSnapshot().getSourceRevision());
            assertNotNull(doc.getEvidenceSnapshot().getHash());
            assertFalse(doc.getEvidenceSnapshot().getHash().isBlank());
            assertTrue(doc.getGuard().getIssueItems().stream()
                    .anyMatch(i -> "AUDIT_UNAVAILABLE".equals(i.getCode())
                            && "MODEL".equals(i.getSource())
                            && "WARN".equals(i.getSeverity())));
            verify(repository, atLeastOnce()).update(doc);
        } finally {
            executor.shutdownNow();
        }
    }

    private static ResultTabHandler handler(
            CaseAnalysisResultTabEnum tab,
            ResultProjectionTab projectionTab,
            ResultProjectionOrchestrator orchestrator) {
        return new ResultTabHandler() {
            @Override
            public CaseAnalysisResultTabEnum tab() {
                return tab;
            }

            @Override
            public void handle(CaseAnalysisContext ctx) {
                orchestrator.projectTab(ctx, projectionTab);
            }
        };
    }

    private static CaseAnalysisSessionDocument preparedDocument() {
        CaseAnalysisSessionDocument doc = EvidenceMatrixProjectorTest.document();
        doc.getOrganize().setCanRunDownstream(true);
        doc.getOrganize().setCauseOfAction("买卖合同纠纷");
        CaseDisputeItem dispute = new CaseDisputeItem();
        dispute.setId("issue-1");
        dispute.setTitle("价款请求是否成立");
        doc.setDisputes(List.of(dispute));
        AuthorityRef authority = new AuthorityRef();
        authority.setRetrievalHitId("law-current");
        authority.setAuthorityType(AuthorityRef.AuthorityType.NORMATIVE);
        authority.setTitle("中华人民共和国民法典");
        authority.setArticleOrCaseNo("第五百零九条");
        authority.setTextAnchor("依法全面履行义务");
        authority.setIssueIds(List.of("issue-1"));
        authority.setValidationStatus(AuthorityRef.ValidationStatus.VERIFIED);
        authority.setSessionId("session-1");
        authority.setRevision("7");
        authority.setSourceRefs(List.of(EvidenceMatrixProjectorTest.source("law-current", "raw law")));
        doc.setAuthorityRefs(List.of(authority));
        doc.getIssueConclusions().get(0).setAuthorityRefs(List.of("law-current"));
        doc.getOrganize().getPropositions().get(0).setSourceRefs(List.of(
                EvidenceMatrixProjectorTest.source("ev-support", "raw"),
                EvidenceMatrixProjectorTest.source("ev-adverse", "raw")));
        doc.getOrganize().getPropositions().get(1).setSourceRefs(List.of(
                EvidenceMatrixProjectorTest.source("ev-weak", "raw")));
        return doc;
    }
}
