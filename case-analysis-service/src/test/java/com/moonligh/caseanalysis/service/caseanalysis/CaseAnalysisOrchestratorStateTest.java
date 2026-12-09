package com.moonligh.caseanalysis.service.caseanalysis;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.when;

import com.moonligh.caseanalysis.domain.caseanalysis.enums.CaseAnalysisStatusEnum;
import com.moonligh.caseanalysis.domain.caseanalysis.enums.CaseAnalysisStepEnum;
import com.moonligh.caseanalysis.domain.caseanalysis.model.CaseAnalysisResults;
import com.moonligh.caseanalysis.domain.caseanalysis.model.CaseDisputeItem;
import com.moonligh.caseanalysis.domain.caseanalysis.model.CaseGuardResult;
import com.moonligh.caseanalysis.domain.caseanalysis.model.CaseOrganizeSnapshot;
import com.moonligh.caseanalysis.domain.caseanalysis.res.SessionDetailRes;
import com.moonligh.caseanalysis.domain.caseanalysis.res.SessionListItem;
import com.moonligh.caseanalysis.domain.caseanalysis.res.SessionListRes;
import com.moonligh.caseanalysis.infra.caeval.CaseAnalysisEvalReporter;
import com.moonligh.caseanalysis.infra.caseanalysis.CaseAnalysisSessionDocument;
import com.moonligh.caseanalysis.infra.caseanalysis.CaseAnalysisSessionRepository;
import com.moonligh.caseanalysis.infra.caseanalysis.CaseAnalysisSyncProperties;
import com.moonligh.caseanalysis.infra.export.DocxExportPort;
import com.moonligh.caseanalysis.infra.export.DocxExportResult;
import com.moonligh.caseanalysis.infra.llmusage.CaseAnalysisSessionUsageSummary;
import com.moonligh.caseanalysis.infra.pkulaw.PkuLawProperties;
import com.moonligh.caseanalysis.domain.caseanalysis.model.CaseSyncSnapshot;
import com.moonligh.caseanalysis.domain.caseanalysis.ledger.AnalysisElement;
import com.moonligh.caseanalysis.domain.caseanalysis.ledger.Importance;
import com.moonligh.caseanalysis.domain.caseanalysis.ledger.SupportStatus;
import com.moonligh.caseanalysis.domain.document.res.AttachmentUploadRes;
import com.moonligh.caseanalysis.service.attachment.AttachmentService;
import com.moonligh.caseanalysis.domain.caseanalysis.model.NodeRunRecord;
import com.moonligh.caseanalysis.service.caseanalysis.quality.CaseAnalysisRepairJobService;
import com.moonligh.caseanalysis.service.caseanalysis.pipeline.CaseAnalysisResultComposite;
import com.moonligh.caseanalysis.service.caseanalysis.pipeline.CaseAnalysisStageRunner;
import com.moonligh.caseanalysis.service.caseanalysis.pipeline.DisputeStage;
import com.moonligh.caseanalysis.service.caseanalysis.retrieval.CaseQueryComposer;
import com.moonligh.caseanalysis.service.caseanalysis.dispute.IssueCandidateLibrary;
import com.moonligh.caseanalysis.service.caseanalysis.opinion.IssueConclusionCompiler;
import com.moonligh.caseanalysis.service.caseanalysis.research.AuthorityRefVerifier;
import com.moonligh.caseanalysis.service.caseanalysis.research.ResearchQuestionFactory;
import com.moonligh.caseanalysis.service.caseanalysis.enterprise.CaseKnowledgeProjector;
import com.moonligh.caseanalysis.service.caseanalysis.enterprise.ScenarioCapabilityRegistry;
import org.mockito.Mockito;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.ExecutorService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class CaseAnalysisOrchestratorStateTest {

    @Test
    void ordinaryTabRegenDoesNotAdoptPreviousStep3Claim() {
        CaseAnalysisSessionDocument doc = CaseAnalysisSessionDocument.builder()
                .nextStepActionId("old-step3")
                .nextStepActionStatus("SUCCEEDED")
                .build();

        assertNull(CaseAnalysisOrchestratorImpl.resultsRunClaim(doc, null));
        assertEquals("current-step3", CaseAnalysisOrchestratorImpl.resultsRunClaim(doc, "current-step3"));
    }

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

    private CaseAnalysisOrchestratorImpl orchestrator;

    @BeforeEach
    void setUp() {
        org.mockito.Mockito.lenient().when(repairJobService.findActive(org.mockito.ArgumentMatchers.any()))
                .thenReturn(null);
        org.mockito.Mockito.lenient().when(repository.updateIfVersion(
                org.mockito.ArgumentMatchers.any(), org.mockito.ArgumentMatchers.anyInt()))
                .thenReturn(true);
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
    }

    @Test
    void clearDownstreamFromSync() {
        CaseAnalysisSessionDocument doc = sampleDoneSession();
        doc.setInputRevision(1L);
        doc.setFactRevision(2L);
        doc.setIssueRevision(3L);
        doc.setResultVersion(2);
        doc.setPendingResultVersion(3);
        orchestrator.clearDownstream(doc, CaseAnalysisStepEnum.SYNC);
        assertNull(doc.getOrganize());
        assertNull(doc.getDisputes());
        assertNull(doc.getResults());
        assertNull(doc.getGuard());
        assertNull(doc.getResultVersion());
        assertNull(doc.getPendingResultVersion());
        assertNull(doc.getPendingResults());
        assertNull(doc.getPreviousResults());
        assertTrue(doc.getResultsMeta().isEmpty());
        assertTrue(doc.getPendingResultsMeta().isEmpty());
        assertEquals(2L, doc.getInputRevision());
        assertEquals(3L, doc.getFactRevision());
        assertEquals(4L, doc.getIssueRevision());
    }

    @Test
    void clearDownstreamFromOrganize() {
        CaseAnalysisSessionDocument doc = sampleDoneSession();
        doc.setInputRevision(1L);
        doc.setFactRevision(2L);
        doc.setIssueRevision(3L);
        orchestrator.clearDownstream(doc, CaseAnalysisStepEnum.ORGANIZE);
        assertNotNull(doc.getOrganize());
        assertNull(doc.getDisputes());
        assertNull(doc.getResults());
        assertEquals(1L, doc.getInputRevision());
        assertEquals(3L, doc.getFactRevision());
        assertEquals(4L, doc.getIssueRevision());
    }

    @Test
    void clearDownstreamFromDispute() {
        CaseAnalysisSessionDocument doc = sampleDoneSession();
        doc.setIssueRevision(3L);
        orchestrator.clearDownstream(doc, CaseAnalysisStepEnum.DISPUTE);
        assertNotNull(doc.getDisputes());
        assertNull(doc.getResults());
        assertEquals(4L, doc.getIssueRevision());
    }

    @Test
    void assertRunnableThrowsWhenRunning() {
        CaseAnalysisSessionDocument doc = CaseAnalysisSessionDocument.builder()
                .sessionId("running")
                .status(CaseAnalysisStatusEnum.RUNNING.getCode())
                .nodeRuns(List.of(NodeRunRecord.builder()
                        .runId("active-1")
                        .step("RESULTS")
                        .promptNode("P06")
                        .status("RUNNING")
                        .startedAt(java.time.Instant.now().toString())
                        .build()))
                .build();
        org.mockito.Mockito.when(repairJobService.findActive(doc)).thenReturn(null);
        IllegalStateException ex =
                assertThrows(IllegalStateException.class, () -> orchestrator.assertRunnable(doc));
        assertTrue(ex.getMessage().contains("正在分析"));
    }

    @Test
    void reconcileDoesNotUnlockFreshClaimBeforeNodeRunExists() {
        CaseAnalysisSessionDocument doc = CaseAnalysisSessionDocument.builder()
                .sessionId("fresh-claim")
                .status(CaseAnalysisStatusEnum.RUNNING.getCode())
                .nextStepActionStatus("RUNNING")
                .nextStepClaimedAtMs(System.currentTimeMillis())
                .build();

        orchestrator.reconcileNextStepState(doc);

        assertEquals(CaseAnalysisStatusEnum.RUNNING.getCode(), doc.getStatus());
        verify(repository, never()).update(doc);
    }

    @Test
    void createSessionDelegatesToRepository() {
        when(repository.create()).thenReturn("sid001");
        assertEquals("sid001", orchestrator.createSession());
        verify(repository).create();
    }

    @Test
    void deleteDelegates() {
        CaseAnalysisSessionDocument doc = CaseAnalysisSessionDocument.builder()
                .sessionId("sid").inputRevision(0L).rowVersion(0).build();
        when(repository.findById("sid")).thenReturn(Optional.of(doc));
        when(repository.deleteIfVersion("sid", 0)).thenReturn(true);
        var req = new com.moonligh.caseanalysis.domain.caseanalysis.req.CaseDeleteReq();
        req.setSessionId("sid");
        req.setExpectedRevision(0L);
        req.setActionId("delete-1");
        orchestrator.delete(req);
        verify(repository).deleteIfVersion("sid", 0);
    }

    @Test
    void saveOrganizePersistsAndClearsDownstream() {
        CaseAnalysisSessionDocument doc = sampleDoneSession();
        when(repository.findById("sid")).thenReturn(Optional.of(doc));
        CaseOrganizeSnapshot snap = new CaseOrganizeSnapshot();
        snap.setCauseOfAction("合同纠纷");
        when(caseCauseGate.normalize(snap, true, null, false)).thenReturn(snap);
        orchestrator.saveOrganize("sid", snap);
        ArgumentCaptor<CaseAnalysisSessionDocument> captor =
                ArgumentCaptor.forClass(CaseAnalysisSessionDocument.class);
        verify(repository).update(captor.capture());
        CaseAnalysisSessionDocument saved = captor.getValue();
        assertEquals("合同纠纷", saved.getOrganize().getCauseOfAction());
        assertNull(saved.getDisputes());
        assertEquals(1L, saved.getFactRevision());
    }

    @Test
    void saveDisputesMakesHumanDraftCurrentAndAdvancesIssueRevision() {
        CaseAnalysisSessionDocument doc = sampleDoneSession();
        doc.setIssueRevision(4L);
        when(repository.findById("sid")).thenReturn(Optional.of(doc));
        CaseDisputeItem savedDispute = new CaseDisputeItem();
        savedDispute.setId("human-d1");

        orchestrator.saveDisputes("sid", List.of(savedDispute));

        assertEquals(5L, doc.getIssueRevision());
        assertEquals("human-d1", doc.getDisputes().get(0).getId());
        assertNull(doc.getResults());
    }

    @Test
    void saveCanonicalDisputesRebindsRevisionAndOnlyStalesPublishedResults() {
        CaseAnalysisSessionDocument doc = sampleDoneSession();
        AnalysisElement element = new AnalysisElement();
        element.setElementId("e-1");
        element.setElementCode("OBLIGATION_TRIGGER");
        element.setName("付款条件");
        element.setDomain("CONTRACT");
        element.setImportance(Importance.CRITICAL);
        element.setSupportStatus(SupportStatus.UNKNOWN);
        doc.setFactRevision(2L);
        doc.setIssueRevision(3L);
        doc.getOrganize().setLedgerFactRevision("2");
        doc.getOrganize().setElements(List.of(element));
        CaseAnalysisResults published = new CaseAnalysisResults();
        doc.setResults(published);
        doc.setDisputeRev(4L);
        doc.setResultsDisputeRev(4L);
        CanonicalIssueAnalysisService canonical = new CanonicalIssueAnalysisService(
                new IssueCandidateLibrary(), new ResearchQuestionFactory(),
                new AuthorityRefVerifier(), new IssueConclusionCompiler());
        canonical.compileCurrentRevision(doc);
        var oldIssue = doc.getAnalysisIssues().get(0);
        org.springframework.test.util.ReflectionTestUtils.setField(
                orchestrator, "canonicalIssueAnalysisService", canonical);
        when(repository.findById("sid")).thenReturn(Optional.of(doc));
        CaseDisputeItem saved = new CaseDisputeItem();
        saved.setId("display-1");
        saved.setCanonicalIssueId(oldIssue.getIssueId());
        saved.setTitle("付款条件是否已经成就？");

        orchestrator.saveDisputes("sid", List.of(saved));

        assertEquals(4L, doc.getIssueRevision());
        assertEquals(com.moonligh.caseanalysis.domain.caseanalysis.ledger.AnalysisIssue.Status.STALE, oldIssue.getStatus());
        assertTrue(doc.getAnalysisIssues().stream().allMatch(row -> "4".equals(row.getRevision())));
        assertEquals(published, doc.getResults());
        SessionDetailRes detail = orchestrator.detail("sid");
        assertTrue(Boolean.TRUE.equals(detail.getResultsStale()));
        assertEquals(doc.getAnalysisIssues().size(), detail.getAnalysisIssues().size());
        assertEquals(doc.getResearchQuestions().size(), detail.getResearchQuestions().size());
        assertEquals(doc.getIssueConclusions().size(), detail.getIssueConclusions().size());
        assertEquals(doc.getAuthorityRefs().size(), detail.getAuthorityRefs().size());
        assertEquals(doc.getAnalysisIssues().size(), detail.getCanonicalSummary().get("issues"));
    }

    @Test
    void canonicalReadsAndStep3FailOnRevisionMismatch() {
        CaseAnalysisSessionDocument doc = sampleDoneSession();
        doc.setIssueRevision(2L);
        var issue = new com.moonligh.caseanalysis.domain.caseanalysis.ledger.AnalysisIssue();
        issue.setIssueId("issue-1");
        issue.setStatus(com.moonligh.caseanalysis.domain.caseanalysis.ledger.AnalysisIssue.Status.ACTIVE);
        issue.setRevision("1");
        var conclusion = new com.moonligh.caseanalysis.domain.caseanalysis.ledger.IssueConclusion();
        conclusion.setIssueId("issue-1");
        conclusion.setRevision("1");
        CaseDisputeItem dispute = new CaseDisputeItem();
        dispute.setId("d1");
        dispute.setCanonicalIssueId("issue-1");
        doc.setAnalysisIssues(new java.util.ArrayList<>(List.of(issue)));
        doc.setIssueConclusions(new java.util.ArrayList<>(List.of(conclusion)));
        doc.setDisputes(new java.util.ArrayList<>(List.of(dispute)));
        CanonicalIssueAnalysisService canonical = new CanonicalIssueAnalysisService(
                new IssueCandidateLibrary(), new ResearchQuestionFactory(),
                new AuthorityRefVerifier(), new IssueConclusionCompiler());
        org.springframework.test.util.ReflectionTestUtils.setField(
                orchestrator, "canonicalIssueAnalysisService", canonical);
        when(repository.findById("sid")).thenReturn(Optional.of(doc));

        var detail = orchestrator.detail("sid");
        assertEquals(false, detail.getPublishable());
        assertEquals("STALE_RESULT", detail.getBlockedCode());
        assertTrue(detail.getCanonicalWarnings().stream().anyMatch(w -> w.contains("STALE_RESULT")));
        com.moonligh.caseanalysis.domain.caseanalysis.req.NextStepReq req =
                new com.moonligh.caseanalysis.domain.caseanalysis.req.NextStepReq();
        req.setSessionId("sid");
        req.setAction(com.moonligh.caseanalysis.domain.caseanalysis.enums.CaseAnalysisNextStepAction.STEP3_NEXT);
        req.setActionId("a1");
        req.setExpectedRevision(2L);
        assertTrue(assertThrows(IllegalStateException.class, () -> orchestrator.nextStep(req))
                .getMessage().contains("ISSUE_REVISION_MISMATCH"));
    }

    @Test
    void confirmPartyResolutionAdvancesFactRevision() {
        var party = new com.moonligh.caseanalysis.domain.caseanalysis.model.PartyResolution();
        party.setPartyId("party-1");
        CaseAnalysisSessionDocument doc = CaseAnalysisSessionDocument.builder()
                .sessionId("sid")
                .factRevision(2L)
                .partyResolutions(List.of(party))
                .build();
        when(repository.findById("sid")).thenReturn(Optional.of(doc));
        var req = new com.moonligh.caseanalysis.domain.caseanalysis.req.PartyResolutionConfirmReq();
        req.setSessionId("sid");
        req.setPartyId("party-1");
        req.setStatus("REJECTED");
        req.setExpectedRevision(2L);
        req.setActionId("party-confirm-1");

        orchestrator.confirmPartyResolution(req);

        assertEquals(3L, doc.getFactRevision());
    }

    @Test
    void acceptedFactConflictFlowsBackAsLawyerConfirmedAndMarksCanonicalStale() {
        var fact = new com.moonligh.caseanalysis.domain.caseanalysis.model.FactItem();
        fact.setFactId("fact-1");
        fact.setStatement("律师裁决：设备已经交付");
        var evidence = new com.moonligh.caseanalysis.domain.caseanalysis.model.EvidenceRef();
        evidence.setEvidenceId("ev-1");
        evidence.setStatus("VERIFIED");
        var evidenceSnapshot = new com.moonligh.caseanalysis.domain.caseanalysis.model.EvidenceSnapshot();
        evidenceSnapshot.setEvidence(List.of(evidence));
        var organize = new com.moonligh.caseanalysis.domain.caseanalysis.model.CaseOrganizeSnapshot();
        organize.setLedgerFactRevision("5");
        CaseAnalysisSessionDocument doc = CaseAnalysisSessionDocument.builder()
                .sessionId("sid")
                .factRevision(5L)
                .factLedger(List.of(fact))
                .evidenceSnapshot(evidenceSnapshot)
                .organize(organize)
                .build();
        when(repository.findById("sid")).thenReturn(Optional.of(doc));
        var req = new com.moonligh.caseanalysis.domain.caseanalysis.req.FactLedgerResolveConflictReq();
        req.setSessionId("sid");
        req.setFactId("fact-1");
        req.setResolution("ACCEPTED");
        req.setEvidenceIds(List.of("ev-1"));
        req.setExpectedRevision(5L);
        req.setActionId("fact-resolve-1");

        orchestrator.resolveFactConflict(req);

        assertEquals(6L, doc.getFactRevision());
        assertEquals("5", doc.getOrganize().getLedgerFactRevision());
        var canonicalFact = doc.getOrganize().getCaseFacts().stream()
                .filter(row -> "律师裁决：设备已经交付".equals(row.getProposition()))
                .findFirst()
                .orElseThrow();
        assertEquals(
                com.moonligh.caseanalysis.domain.caseanalysis.ledger.InformationState.LAWYER_CONFIRMED,
                canonicalFact.getInformationState());
        assertEquals("LAWYER_CONFIRMED", canonicalFact.getStatus());
    }

    @Test
    void humanSavedOrganizeCannotBypassFailedServerP03() {
        CaseAnalysisSessionDocument doc = sampleDoneSession();
        doc.getOrganize().setCanRunDownstream(true);
        doc.setNodeRuns(List.of(NodeRunRecord.builder()
                .promptNode("P03")
                .status("FAILED")
                .build()));
        when(repository.findById("sid")).thenReturn(Optional.of(doc));

        IllegalStateException error =
                assertThrows(IllegalStateException.class, () -> orchestrator.runDisputes("sid"));

        assertTrue(error.getMessage().contains("P03_NOT_READY"));
        verify(stageRunner, never()).run(
                org.mockito.ArgumentMatchers.eq(CaseAnalysisStepEnum.DISPUTE),
                org.mockito.ArgumentMatchers.any());
    }

    @Test
    void detailHydratesOcrAttachmentsFromSessionIds() {
        CaseAnalysisSessionDocument doc = sampleDoneSession();
        doc.setAttachmentIds(List.of("att-ocr-1"));
        when(repository.findById("sid")).thenReturn(Optional.of(doc));
        when(attachmentService.organizeStatus("att-ocr-1")).thenReturn(AttachmentUploadRes.builder()
                .attachmentId("att-ocr-1")
                .fileName("采购合同.pdf")
                .polishedText("【附件：采购合同.pdf 第 1/1 页】\n合同约定验收后30日内付款")
                .extractStatus(1)
                .organizeStatus("OK")
                .build());
        SessionDetailRes detail = orchestrator.detail("sid");
        assertEquals(1, detail.getAttachments().size());
        assertEquals("采购合同.pdf", detail.getAttachments().get(0).getFileName());
        assertTrue(detail.getAttachments().get(0).getPolishedText().contains("验收后30日内付款"));
    }

    @Test
    void detailSkipsMissingAttachmentsSoHistoryStillOpens() {
        CaseAnalysisSessionDocument doc = sampleDoneSession();
        doc.setAttachmentIds(List.of("gone"));
        when(repository.findById("sid")).thenReturn(Optional.of(doc));
        when(attachmentService.organizeStatus("gone")).thenThrow(new IllegalArgumentException("附件不存在或已失效：gone"));
        SessionDetailRes detail = orchestrator.detail("sid");
        assertNotNull(detail.getOrganize());
        assertTrue(detail.getAttachments().isEmpty());
    }

    @Test
    void organizeFailureKeepsReadySoHistoryIsNotAnError() {
        CaseAnalysisSessionDocument doc = sampleDoneSession();
        CaseSyncSnapshot sync = new CaseSyncSnapshot();
        sync.setSummary("买卖合同欠款");
        doc.setSync(sync);
        doc.setStep(CaseAnalysisStepEnum.SYNC.getCode());
        doc.setStatus(CaseAnalysisStatusEnum.READY.getCode());
        doc.setResults(null);
        when(repository.findById("sid")).thenReturn(Optional.of(doc));
        Mockito.doThrow(new IllegalStateException("P03 超时"))
                .when(stageRunner)
                .run(org.mockito.ArgumentMatchers.eq(CaseAnalysisStepEnum.ORGANIZE), org.mockito.ArgumentMatchers.any());
        IllegalStateException ex =
                assertThrows(IllegalStateException.class, () -> orchestrator.runOrganize("sid"));
        assertTrue(ex.getMessage().contains("案情梳理失败"));
        ArgumentCaptor<CaseAnalysisSessionDocument> captor =
                ArgumentCaptor.forClass(CaseAnalysisSessionDocument.class);
        verify(repository, org.mockito.Mockito.atLeastOnce()).update(captor.capture());
        CaseAnalysisSessionDocument last = captor.getAllValues().get(captor.getAllValues().size() - 1);
        assertEquals(CaseAnalysisStatusEnum.READY.getCode(), last.getStatus());
        assertNull(last.getErrorMessage());
    }

    @Test
    void listOmitsSessionsThatNeverFinishedStepOne() {
        SessionListItem withTitle = new SessionListItem();
        withTitle.setSessionId("sid");
        withTitle.setTitle("买卖合同欠款");
        withTitle.setStep(CaseAnalysisStepEnum.ORGANIZE.getCode());
        withTitle.setStatus(CaseAnalysisStatusEnum.READY.getCode());
        when(repository.listItems(org.mockito.ArgumentMatchers.anyInt())).thenReturn(List.of(withTitle));
        SessionListRes list = orchestrator.list(10);
        assertEquals(1, list.getTotal());
        assertEquals("sid", list.getItems().get(0).getSessionId());
    }

    @Test
    void listAndDetail() {
        CaseAnalysisSessionDocument doc = sampleDoneSession();
        CaseSyncSnapshot sync = new CaseSyncSnapshot();
        sync.setSummary("买卖合同欠款");
        doc.setSync(sync);
        SessionListItem itemRow = new SessionListItem();
        itemRow.setSessionId("sid");
        itemRow.setTitle(doc.getTitle() == null ? "买卖合同欠款" : doc.getTitle());
        itemRow.setStep(doc.getStep());
        itemRow.setStatus(doc.getStatus());
        when(repository.listItems(org.mockito.ArgumentMatchers.anyInt())).thenReturn(List.of(itemRow));
        when(repository.findById("sid")).thenReturn(Optional.of(doc));
        SessionListRes list = orchestrator.list(10);
        assertEquals(1, list.getTotal());
        SessionListItem item = list.getItems().get(0);
        assertEquals("sid", item.getSessionId());
        SessionDetailRes detail = orchestrator.detail("sid");
        assertEquals("sid", detail.getSessionId());
        assertNotNull(detail.getOrganize());
    }

    @Test
    void exportResultsUsesLegalOpinionFileName() {
        CaseAnalysisSessionDocument doc = sampleDoneSession();
        when(repository.findById("sid")).thenReturn(Optional.of(doc));
        DocxExportResult out = orchestrator.exportResults(exportReq(doc));
        assertEquals("法律意见分析.docx", out.fileName());
        assertEquals("EXPORT_PENDING", out.status());
        assertNotNull(out.exportId());
        assertEquals(1, doc.getExportOutbox().size());
        assertEquals("PENDING", doc.getExportOutbox().get(0).getStatus());
    }

    @Test
    void exportResultsRequiresGeneratedResults() {
        CaseAnalysisSessionDocument doc = sampleDoneSession();
        doc.setResults(null);
        when(repository.findById("sid")).thenReturn(Optional.of(doc));
        IllegalArgumentException ex =
                assertThrows(IllegalArgumentException.class, () -> orchestrator.exportResults(exportReq(doc)));
        assertTrue(ex.getMessage().contains("成果"));
    }

    @Test
    void exportStatusReadsExactPersistedOutboxJob() {
        CaseAnalysisSessionDocument doc = sampleDoneSession();
        var job = new com.moonligh.caseanalysis.domain.caseanalysis.model.ExportOutboxRecord();
        job.setExportId("exp-1");
        job.setStatus("SUCCEEDED");
        job.setFileName("法律意见分析.docx");
        job.setStorageKey("exports/exp-1.docx");
        job.setDownloadUrl("https://download.example/exp-1");
        job.setExpireSeconds(600L);
        doc.setExportOutbox(new java.util.ArrayList<>(java.util.List.of(job)));
        when(repository.findById("sid")).thenReturn(Optional.of(doc));
        var req = new com.moonligh.caseanalysis.domain.caseanalysis.req.ExportStatusReq();
        req.setSessionId("sid");
        req.setExportId("exp-1");

        var out = orchestrator.exportStatus(req);

        assertEquals("SUCCEEDED", out.getStatus());
        assertEquals("exp-1", out.getExportId());
        assertEquals("https://download.example/exp-1", out.getDownloadUrl());
    }

    private static com.moonligh.caseanalysis.domain.caseanalysis.req.ResultsExportReq exportReq(
            CaseAnalysisSessionDocument doc) {
        var req = new com.moonligh.caseanalysis.domain.caseanalysis.req.ResultsExportReq();
        req.setSessionId("sid");
        req.setExpectedRevision(doc.getIssueRevision() == null ? 0L : doc.getIssueRevision());
        req.setActionId("export-" + java.util.UUID.randomUUID());
        return req;
    }

    private CaseAnalysisSessionDocument sampleDoneSession() {
        CaseOrganizeSnapshot organize = new CaseOrganizeSnapshot();
        organize.setCauseOfAction("合同纠纷");
        CaseDisputeItem dispute = new CaseDisputeItem();
        dispute.setTitle("焦点");
        CaseAnalysisResults results = new CaseAnalysisResults();
        CaseAnalysisResults.OpinionBlock opinion = new CaseAnalysisResults.OpinionBlock();
        opinion.setTitle("意见");
        results.setOpinion(opinion);
        CaseGuardResult guard = new CaseGuardResult();
        guard.setPassed(true);
        return CaseAnalysisSessionDocument.builder()
                .sessionId("sid")
                .title("样例")
                .step(CaseAnalysisStepEnum.RESULT.getCode())
                .status(CaseAnalysisStatusEnum.DONE.getCode())
                .organize(organize)
                .disputes(List.of(dispute))
                .results(results)
                .guard(guard)
                .createdAt(LocalDateTime.now())
                .updatedAt(LocalDateTime.now())
                .build();
    }
}
