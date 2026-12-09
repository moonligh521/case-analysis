package com.moonligh.caseanalysis.service.caseanalysis;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assertions.assertTimeoutPreemptively;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.moonligh.caseanalysis.common.core.exception.LegalAiException;
import com.moonligh.caseanalysis.domain.caseanalysis.enums.CaseAnalysisNextStepAction;
import com.moonligh.caseanalysis.domain.caseanalysis.model.CaseOrganizeSnapshot;
import com.moonligh.caseanalysis.domain.caseanalysis.ledger.AnalysisElement;
import com.moonligh.caseanalysis.domain.caseanalysis.ledger.AnalysisProposition;
import com.moonligh.caseanalysis.domain.caseanalysis.ledger.SupportStatus;
import com.moonligh.caseanalysis.domain.caseanalysis.model.CaseSyncSnapshot;
import com.moonligh.caseanalysis.domain.caseanalysis.model.StandaloneInputPack;
import com.moonligh.caseanalysis.domain.caseanalysis.model.NodeRunRecord;
import com.moonligh.caseanalysis.domain.caseanalysis.req.NextStepReq;
import com.moonligh.caseanalysis.domain.caseanalysis.res.NextStepRes;
import com.moonligh.caseanalysis.infra.caseanalysis.CaseAnalysisSessionDocument;
import com.moonligh.caseanalysis.infra.caseanalysis.CaseAnalysisSessionRepository;
import com.moonligh.caseanalysis.material.CaseMaterialFactSet;
import com.moonligh.caseanalysis.material.MaterialArtifactQuery;
import com.moonligh.caseanalysis.material.MaterialFactQuery;
import java.time.Duration;
import java.util.Optional;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class CaseAnalysisNextStepServiceTest {

    @Mock
    private CaseAnalysisSessionRepository repository;

    private final AtomicInteger starts = new AtomicInteger();
    private CaseAnalysisNextStepService service;

    @BeforeEach
    void setUp() {
        lenient().when(repository.updateIfVersion(any(), anyInt())).thenReturn(true);
        service = testService((sessionId, action, actionId, runId) -> {
                    starts.incrementAndGet();
                    return new CaseAnalysisNextStepExecution(
                            action == CaseAnalysisNextStepAction.STEP2_NEXT ? "SUCCEEDED" : "RUNNING");
                });
    }

    @Test
    void rejectsStep2WhenP03IsNotCurrent() {
        CaseAnalysisSessionDocument doc = CaseAnalysisSessionDocument.builder()
                .sessionId("sid")
                .factRevision(2L)
                .organize(new CaseOrganizeSnapshot())
                .build();
        when(repository.findById("sid")).thenReturn(Optional.of(doc));

        LegalAiException error = assertThrows(
                LegalAiException.class,
                () -> service.nextStep(req(CaseAnalysisNextStepAction.STEP2_NEXT, 2L, "a-1")));

        assertEquals("P03_NOT_READY", error.getErrorCode());
        assertEquals(0, starts.get());
    }

    @Test
    void rejectsLegacyP03WithoutCanonicalFactRevision() {
        CaseOrganizeSnapshot organize = new CaseOrganizeSnapshot();
        organize.setCanRunDownstream(false);
        CaseAnalysisSessionDocument doc = CaseAnalysisSessionDocument.builder()
                .sessionId("sid")
                .factRevision(2L)
                .organize(organize)
                .nodeRuns(List.of(NodeRunRecord.builder()
                        .promptNode("P03")
                        .status("SUCCEEDED")
                        .qualityStatus("PASSED")
                        .build()))
                .build();
        when(repository.findById("sid")).thenReturn(Optional.of(doc));

        LegalAiException error = assertThrows(
                LegalAiException.class,
                () -> service.nextStep(req(CaseAnalysisNextStepAction.STEP2_NEXT, 2L, "a-legacy")));

        assertEquals("P03_NOT_READY", error.getErrorCode());
        assertEquals(0, starts.get());
    }

    @Test
    void rejectsCanonicalLedgerBoundToStaleFactRevision() {
        CaseOrganizeSnapshot organize = canonicalOrganize("1");
        CaseAnalysisSessionDocument doc = CaseAnalysisSessionDocument.builder()
                .sessionId("sid")
                .factRevision(2L)
                .organize(organize)
                .nodeRuns(List.of(NodeRunRecord.builder()
                        .promptNode("P03").status("SUCCEEDED").qualityStatus("PASSED").build()))
                .build();
        when(repository.findById("sid")).thenReturn(Optional.of(doc));

        LegalAiException error = assertThrows(
                LegalAiException.class,
                () -> service.nextStep(req(CaseAnalysisNextStepAction.STEP2_NEXT, 2L, "stale-ledger")));

        assertEquals("P03_NOT_READY", error.getErrorCode());
        assertEquals(0, starts.get());
    }

    @Test
    void acceptsCanonicalLedgerAtomicallyBoundToCurrentFactRevision() {
        CaseOrganizeSnapshot organize = canonicalOrganize("2");
        CaseAnalysisSessionDocument doc = CaseAnalysisSessionDocument.builder()
                .sessionId("sid")
                .factRevision(2L)
                .organize(organize)
                .nodeRuns(List.of(NodeRunRecord.builder()
                        .promptNode("P03").status("SUCCEEDED").qualityStatus("PASSED").build()))
                .build();
        when(repository.findById("sid")).thenReturn(Optional.of(doc));

        NextStepRes result =
                service.nextStep(req(CaseAnalysisNextStepAction.STEP2_NEXT, 2L, "current-ledger"));

        assertEquals("SUCCEEDED", result.getStatus());
        assertEquals(1, starts.get());
    }

    @Test
    void rejectsHumanSavedOrganizeWhenClientOnlyClaimsP03Ready() {
        CaseOrganizeSnapshot organize = new CaseOrganizeSnapshot();
        organize.setCanRunDownstream(true);
        CaseAnalysisSessionDocument doc = CaseAnalysisSessionDocument.builder()
                .sessionId("sid")
                .factRevision(3L)
                .organize(organize)
                .build();
        when(repository.findById("sid")).thenReturn(Optional.of(doc));

        LegalAiException error = assertThrows(
                LegalAiException.class,
                () -> service.nextStep(req(
                        CaseAnalysisNextStepAction.STEP2_NEXT, 3L, "a-human-fact")));

        assertEquals("P03_NOT_READY", error.getErrorCode());
        assertEquals(organize, doc.getOrganize());
    }

    @Test
    void acceptsHumanSavedDisputesWithoutReplacingThemWithP05() {
        var dispute = new com.moonligh.caseanalysis.domain.caseanalysis.model.CaseDisputeItem();
        dispute.setId("d-human");
        CaseAnalysisSessionDocument doc =
                com.moonligh.caseanalysis.service.caseanalysis.projection.EvidenceMatrixProjectorTest.document();
        doc.setDisputes(List.of(dispute));
        doc.setNodeRuns(List.of(NodeRunRecord.builder()
                .promptNode("P05")
                .status("SUCCEEDED")
                .build()));
        when(repository.findById("session-1")).thenReturn(Optional.of(doc));

        NextStepRes result =
                service.nextStep(step3Req("session-1", 7L, "a-human-issue"));

        assertEquals("RUNNING", result.getStatus());
        assertEquals(List.of("P06", "P07", "P08", "P09", "P10", "P11"), result.getPromptNodes());
        assertEquals("d-human", doc.getDisputes().get(0).getId());
    }

    @Test
    void step3AllowsFreshP05BeforeEvidenceSnapshotIsCreated() {
        var doc = com.moonligh.caseanalysis.service.caseanalysis.projection.EvidenceMatrixProjectorTest.document();
        var dispute = new com.moonligh.caseanalysis.domain.caseanalysis.model.CaseDisputeItem();
        dispute.setId("issue-1");
        doc.setDisputes(List.of(dispute));
        doc.setEvidenceSnapshot(null);
        doc.setNodeRuns(List.of(NodeRunRecord.builder().promptNode("P05").status("SUCCEEDED").build()));
        when(repository.findById("session-1")).thenReturn(Optional.of(doc));

        NextStepRes result =
                service.nextStep(step3Req("session-1", 7L, "fresh-p05-no-evidence"));

        assertEquals("RUNNING", result.getStatus());
        assertEquals(1, starts.get());
    }

    @Test
    void replaysSameActionWithoutStartingSecondRun() {
        CaseAnalysisSessionDocument doc = CaseAnalysisSessionDocument.builder()
                .sessionId("sid")
                .inputRevision(5L)
                .sync(new com.moonligh.caseanalysis.domain.caseanalysis.model.CaseSyncSnapshot())
                .build();
        when(repository.findById("sid")).thenReturn(Optional.of(doc));
        NextStepReq req = req(CaseAnalysisNextStepAction.STEP1_NEXT, 5L, "a-2");

        NextStepRes first = service.nextStep(req);
        NextStepRes replay = service.nextStep(req);

        assertEquals(first.getRunId(), replay.getRunId());
        assertFalse(first.isIdempotentReplay());
        assertTrue(replay.isIdempotentReplay());
        assertEquals(1, starts.get());
        assertEquals(java.util.List.of("P03"), first.getPromptNodes());
        assertEquals("RUNNING", doc.getNextStepActionStatus());
    }

    @Test
    void replaysOriginalResponseBeforeRejectingAdvancedRevision() {
        CaseAnalysisSessionDocument doc = CaseAnalysisSessionDocument.builder()
                .sessionId("sid")
                .inputRevision(6L)
                .sync(new CaseSyncSnapshot())
                .build();
        when(repository.findById("sid")).thenReturn(Optional.of(doc));
        InMemoryCaseAnalysisActionIdempotencyStore store =
                new InMemoryCaseAnalysisActionIdempotencyStore();
        NextStepRes original = new NextStepRes();
        original.setSessionId("sid");
        original.setRevision(5L);
        original.setActionId("advanced-replay");
        original.setAction(CaseAnalysisNextStepAction.STEP1_NEXT);
        original.setRunId("original-run");
        original.setStatus("SUCCEEDED");
        store.claim(com.moonligh.caseanalysis.domain.caseanalysis.model.CaseAnalysisActionRecord.running(
                "sid", 5L, "advanced-replay", CaseAnalysisNextStepAction.STEP1_NEXT,
                original, java.time.Instant.now()).complete(
                        "SUCCEEDED", original, null, null, java.time.Instant.now()));
        service = testService(store, (sessionId, action, actionId, runId) -> {
            starts.incrementAndGet();
            return new CaseAnalysisNextStepExecution("RUNNING");
        }, ignored -> {});

        NextStepRes replay =
                service.nextStep(req(CaseAnalysisNextStepAction.STEP1_NEXT, 5L, "advanced-replay"));

        assertTrue(replay.isIdempotentReplay());
        assertEquals("original-run", replay.getRunId());
        assertEquals("SUCCEEDED", replay.getStatus());
        assertEquals(0, starts.get());
    }

    @Test
    void rejectsReusedActionIdForDifferentActionPayload() {
        CaseAnalysisSessionDocument doc = CaseAnalysisSessionDocument.builder()
                .sessionId("sid")
                .factRevision(5L)
                .organize(canonicalOrganize("5"))
                .build();
        when(repository.findById("sid")).thenReturn(Optional.of(doc));
        InMemoryCaseAnalysisActionIdempotencyStore store =
                new InMemoryCaseAnalysisActionIdempotencyStore();
        NextStepRes original = new NextStepRes();
        original.setSessionId("sid");
        original.setRevision(5L);
        original.setActionId("payload-conflict");
        original.setAction(CaseAnalysisNextStepAction.STEP1_NEXT);
        original.setStatus("SUCCEEDED");
        store.claim(com.moonligh.caseanalysis.domain.caseanalysis.model.CaseAnalysisActionRecord.running(
                "sid", 5L, "payload-conflict", CaseAnalysisNextStepAction.STEP1_NEXT,
                original, java.time.Instant.now()));
        service = testService(store, (sessionId, action, actionId, runId) -> {
            starts.incrementAndGet();
            return new CaseAnalysisNextStepExecution("SUCCEEDED");
        }, ignored -> {});

        LegalAiException error = assertThrows(
                LegalAiException.class,
                () -> service.nextStep(req(
                        CaseAnalysisNextStepAction.STEP2_NEXT, 5L, "payload-conflict")));

        assertEquals("IDEMPOTENCY_CONFLICT", error.getErrorCode());
        assertEquals(0, starts.get());
    }

    @Test
    void rejectsStaleExpectedRevision() {
        CaseAnalysisSessionDocument doc = CaseAnalysisSessionDocument.builder()
                .sessionId("sid")
                .issueRevision(8L)
                .build();
        when(repository.findById("sid")).thenReturn(Optional.of(doc));

        LegalAiException error = assertThrows(
                LegalAiException.class,
                () -> service.nextStep(req(CaseAnalysisNextStepAction.STEP3_NEXT, 7L, "a-3")));

        assertEquals("REVISION_CONFLICT", error.getErrorCode());
        assertEquals(0, starts.get());
    }

    @Test
    void normalizesLegacyIllegalStateToFixedErrorCode() {
        CaseOrganizeSnapshot organize = new CaseOrganizeSnapshot();
        var admission = new com.moonligh.caseanalysis.domain.caseanalysis.model.P03AdmissionDecision();
        admission.setCanRunFullPipeline(true);
        CaseAnalysisSessionDocument doc = CaseAnalysisSessionDocument.builder()
                .sessionId("sid")
                .factRevision(1L)
                .organize(organize)
                .admissionDecision(admission)
                .build();
        when(repository.findById("sid")).thenReturn(Optional.of(doc));
        service = testService((sessionId, action, actionId, runId) -> {
                    throw new IllegalStateException("P03_NOT_READY: server gate rejected");
                });

        LegalAiException error = assertThrows(
                LegalAiException.class,
                () -> service.nextStep(req(CaseAnalysisNextStepAction.STEP2_NEXT, 1L, "a-error")));

        assertEquals("P03_NOT_READY", error.getErrorCode());
    }

    @Test
    void rejectsStep3WhenLatestServerP05Failed() {
        var dispute = new com.moonligh.caseanalysis.domain.caseanalysis.model.CaseDisputeItem();
        dispute.setId("d1");
        dispute.setDescriptionStatus("READY");
        CaseAnalysisSessionDocument doc = CaseAnalysisSessionDocument.builder()
                .sessionId("sid")
                .issueRevision(2L)
                .disputes(List.of(dispute))
                .nodeRuns(List.of(NodeRunRecord.builder()
                        .promptNode("P05")
                        .status("FAILED")
                        .build()))
                .build();
        when(repository.findById("sid")).thenReturn(Optional.of(doc));

        LegalAiException error = assertThrows(
                LegalAiException.class,
                () -> service.nextStep(req(CaseAnalysisNextStepAction.STEP3_NEXT, 2L, "p05-failed")));

        assertEquals("P05_NOT_READY", error.getErrorCode());
    }

    @Test
    void rejectsStep3WhenIssueConclusionSnapshotIsMissing() {
        var doc = com.moonligh.caseanalysis.service.caseanalysis.projection.EvidenceMatrixProjectorTest.document();
        var dispute = new com.moonligh.caseanalysis.domain.caseanalysis.model.CaseDisputeItem();
        dispute.setId("issue-1");
        doc.setDisputes(List.of(dispute));
        doc.setIssueConclusions(List.of());
        doc.setNodeRuns(List.of(NodeRunRecord.builder().promptNode("P05").status("SUCCEEDED").build()));
        when(repository.findById("session-1")).thenReturn(Optional.of(doc));

        LegalAiException error = assertThrows(
                LegalAiException.class,
                () -> service.nextStep(step3Req("session-1", 7L, "missing-conclusion")));

        assertEquals("P05_NOT_READY", error.getErrorCode());
        assertEquals(0, starts.get());
    }

    @Test
    void rejectsStep3WhenIssueConclusionSnapshotIsStale() {
        var doc = com.moonligh.caseanalysis.service.caseanalysis.projection.EvidenceMatrixProjectorTest.document();
        var dispute = new com.moonligh.caseanalysis.domain.caseanalysis.model.CaseDisputeItem();
        dispute.setId("issue-1");
        doc.setDisputes(List.of(dispute));
        doc.getIssueConclusions().get(0).setRevision("6");
        doc.setNodeRuns(List.of(NodeRunRecord.builder().promptNode("P05").status("SUCCEEDED").build()));
        when(repository.findById("session-1")).thenReturn(Optional.of(doc));

        LegalAiException error = assertThrows(
                LegalAiException.class,
                () -> service.nextStep(step3Req("session-1", 7L, "stale-conclusion")));

        assertEquals("STALE_RESULT", error.getErrorCode());
        assertEquals(0, starts.get());
    }

    @Test
    void latestFailedP03OverridesOlderServerAdmissionDecision() {
        var admission = new com.moonligh.caseanalysis.domain.caseanalysis.model.P03AdmissionDecision();
        admission.setCanRunFullPipeline(true);
        CaseAnalysisSessionDocument doc = CaseAnalysisSessionDocument.builder()
                .sessionId("sid")
                .factRevision(3L)
                .organize(new CaseOrganizeSnapshot())
                .admissionDecision(admission)
                .nodeRuns(List.of(NodeRunRecord.builder()
                        .promptNode("P03")
                        .status("FAILED")
                        .build()))
                .build();
        when(repository.findById("sid")).thenReturn(Optional.of(doc));

        LegalAiException error = assertThrows(
                LegalAiException.class,
                () -> service.nextStep(req(CaseAnalysisNextStepAction.STEP2_NEXT, 3L, "latest-p03-failed")));

        assertEquals("P03_NOT_READY", error.getErrorCode());
    }

    @Test
    void infrastructureFailureStays500AndFreshActionIdCanRetry() {
        CaseAnalysisSessionDocument doc = CaseAnalysisSessionDocument.builder()
                .sessionId("sid")
                .inputRevision(1L)
                .rowVersion(0)
                .sync(new CaseSyncSnapshot())
                .build();
        when(repository.findById("sid")).thenReturn(Optional.of(doc));
        AtomicInteger attempts = new AtomicInteger();
        service = testService((sessionId, action, actionId, runId) -> {
                    if (attempts.incrementAndGet() == 1) {
                        throw new IllegalStateException("model timeout");
                    }
                    return new CaseAnalysisNextStepExecution("RUNNING");
                });

        IllegalStateException failure = assertThrows(
                IllegalStateException.class,
                () -> service.nextStep(req(CaseAnalysisNextStepAction.STEP1_NEXT, 1L, "infra-failed")));
        assertEquals("model timeout", failure.getMessage());
        assertEquals("FAILED", doc.getNextStepActionStatus());

        NextStepRes retry =
                service.nextStep(req(CaseAnalysisNextStepAction.STEP1_NEXT, 1L, "infra-retry"));

        assertEquals("RUNNING", retry.getStatus());
        assertEquals(2, attempts.get());
    }

    @Test
    void wrappedBlockedQualityCauseMapsToFixedP05Code() {
        var admission = new com.moonligh.caseanalysis.domain.caseanalysis.model.P03AdmissionDecision();
        admission.setCanRunFullPipeline(true);
        CaseAnalysisSessionDocument doc = CaseAnalysisSessionDocument.builder()
                .sessionId("sid")
                .factRevision(1L)
                .organize(canonicalOrganize("1"))
                .admissionDecision(admission)
                .build();
        when(repository.findById("sid")).thenReturn(Optional.of(doc));
        service = testService((sessionId, action, actionId, runId) -> {
                    throw new IllegalStateException(
                            "争议焦点生成失败",
                            new IllegalStateException("BLOCKED_QUALITY: node=P05 status=MISSING_QUALITY_REPORT"));
                });

        LegalAiException error = assertThrows(
                LegalAiException.class,
                () -> service.nextStep(req(CaseAnalysisNextStepAction.STEP2_NEXT, 1L, "wrapped-quality")));

        assertEquals("P05_NOT_READY", error.getErrorCode());
    }

    @Test
    void successfulStep2AllowsFreshActionIdOnSameRevision() {
        var admission = new com.moonligh.caseanalysis.domain.caseanalysis.model.P03AdmissionDecision();
        admission.setCanRunFullPipeline(true);
        CaseAnalysisSessionDocument doc = CaseAnalysisSessionDocument.builder()
                .sessionId("sid")
                .factRevision(2L)
                .organize(canonicalOrganize("2"))
                .admissionDecision(admission)
                .build();
        when(repository.findById("sid")).thenReturn(Optional.of(doc));
        AtomicInteger attempts = new AtomicInteger();
        service = testService((sessionId, action, actionId, runId) -> {
                    attempts.incrementAndGet();
                    return new CaseAnalysisNextStepExecution("SUCCEEDED");
                });

        service.nextStep(req(CaseAnalysisNextStepAction.STEP2_NEXT, 2L, "success-1"));
        NextStepRes second =
                service.nextStep(req(CaseAnalysisNextStepAction.STEP2_NEXT, 2L, "success-2"));

        assertEquals("SUCCEEDED", second.getStatus());
        assertEquals(2, attempts.get());
    }

    @Test
    void completionCasExhaustionKeepsIdempotencyRunning() {
        var admission = new com.moonligh.caseanalysis.domain.caseanalysis.model.P03AdmissionDecision();
        admission.setCanRunFullPipeline(true);
        CaseAnalysisSessionDocument doc = CaseAnalysisSessionDocument.builder()
                .sessionId("sid")
                .factRevision(2L)
                .rowVersion(0)
                .organize(canonicalOrganize("2"))
                .admissionDecision(admission)
                .nodeRuns(List.of(NodeRunRecord.builder()
                        .promptNode("P03").status("SUCCEEDED").qualityStatus("PASSED").build()))
                .build();
        when(repository.findById("sid")).thenReturn(Optional.of(doc));
        when(repository.updateIfVersion(any(), anyInt()))
                .thenReturn(true, false, false, false);
        InMemoryCaseAnalysisActionIdempotencyStore store =
                new InMemoryCaseAnalysisActionIdempotencyStore();
        service = testService(
                store,
                (sessionId, action, actionId, runId) ->
                        new CaseAnalysisNextStepExecution("SUCCEEDED"),
                ignored -> {});

        LegalAiException error = assertThrows(
                LegalAiException.class,
                () -> service.nextStep(req(
                        CaseAnalysisNextStepAction.STEP2_NEXT, 2L, "cas-exhausted")));

        assertEquals("REVISION_CONFLICT", error.getErrorCode());
        assertEquals(
                "RUNNING",
                store.find("sid", 2L, "cas-exhausted").orElseThrow().status());
    }

    @Test
    void rejectsMissingP02WithFixedErrorCode() {
        CaseAnalysisSessionDocument doc = CaseAnalysisSessionDocument.builder()
                .sessionId("sid")
                .inputRevision(1L)
                .build();
        when(repository.findById("sid")).thenReturn(Optional.of(doc));

        LegalAiException error = assertThrows(
                LegalAiException.class,
                () -> service.nextStep(req(CaseAnalysisNextStepAction.STEP1_NEXT, 1L, "a-p02")));

        assertEquals("P02_NOT_READY", error.getErrorCode());
    }

    @Test
    void step1NextFreezesStandaloneInputPackBeforeStartingP03() throws Exception {
        CaseSyncSnapshot sync = new CaseSyncSnapshot();
        sync.setSummary("甲公司请求乙公司支付货款");
        sync.setAnalysisFocus("付款责任");
        sync.setOurRole("原告");
        sync.setGoal("请求支付货款");
        sync.setCourt("上海市浦东新区人民法院");
        sync.setJudge("张法官");
        sync.setAttachmentDigest(List.of("唯一确认全文-不得重复持久化"));
        CaseAnalysisSessionDocument doc = CaseAnalysisSessionDocument.builder()
                .sessionId("sid")
                .inputRevision(3L)
                .sync(sync)
                .attachmentIds(List.of("a1"))
                .build();
        when(repository.findById("sid")).thenReturn(Optional.of(doc));
        MaterialArtifactQuery artifacts = org.mockito.Mockito.mock(MaterialArtifactQuery.class);
        com.moonligh.caseanalysis.material.MaterialArtifact artifact =
                org.mockito.Mockito.mock(com.moonligh.caseanalysis.material.MaterialArtifact.class);
        when(artifact.attachmentId()).thenReturn("a1");
        when(artifact.artifactRevision()).thenReturn("ocr:1");
        when(artifact.confirmed()).thenReturn(true);
        when(artifact.confirmationRevision()).thenReturn("confirm:1");
        when(artifact.confirmedText()).thenReturn("唯一确认全文-不得重复持久化");
        when(artifact.pageQualities()).thenReturn(List.of());
        when(artifacts.findLatest("a1")).thenReturn(Optional.of(artifact));
        when(artifacts.selection("a1")).thenReturn(
                com.moonligh.caseanalysis.material.MaterialSelection.related());
        MaterialFactQuery facts = org.mockito.Mockito.mock(MaterialFactQuery.class);
        var fact = new CaseMaterialFactSet.CaseMaterialFact(
                "f1", "EVENT", "delivery", java.util.Map.of("description", "设备已交付"),
                List.of(new CaseMaterialFactSet.EvidenceRef(
                        "a1", "采购合同.pdf", 2, 3, "raw-f1", "设备已交付", "0.96")));
        when(facts.findLatestCaseFactSet("sid")).thenReturn(new CaseMaterialFactSet(
                "set-1", "sid", "v1", "CASE_READY", List.of("EVENT"), List.of(),
                List.of(), List.of(fact), List.of()));
        service = new CaseAnalysisNextStepService(
                repository,
                new CaseAnalysisSessionRevisionService(),
                new InMemoryCaseAnalysisActionIdempotencyStore(),
                (sessionId, action, actionId, runId) -> {
                    assertEquals(1, doc.getStandaloneInputPack().materialFacts().size());
                    assertEquals("3", doc.getStandaloneInputPack().inputRevision());
                    return new CaseAnalysisNextStepExecution("RUNNING");
                },
                ignored -> {},
                null,
                new StandaloneInputPackAssembler(artifacts, facts),
                new P02ReadinessGate(new StandaloneInputPackValidator()));

        NextStepRes result =
                service.nextStep(req(CaseAnalysisNextStepAction.STEP1_NEXT, 3L, "freeze-pack"));

        assertEquals("RUNNING", result.getStatus());
        assertEquals("f1", doc.getStandaloneInputPack().materialFacts().get(0).caseFactId());
        assertTrue(!doc.getSync().getAttachmentDigest().isEmpty());
        assertEquals("上海市浦东新区人民法院", doc.getSync().getCourt());
        assertEquals("张法官", doc.getSync().getJudge());
        assertEquals(1, doc.getSync().getAttachmentFactPacks().size());
        assertEquals(List.of("采购合同.pdf"), doc.getSync().getAttachmentFactPackNames());
        var allowed = com.moonligh.caseanalysis.service.caseanalysis.quality.AllowedSourceIdCatalog.from(doc);
        assertTrue(allowed.contains("a1"));
        assertTrue(allowed.contains("f1"));
        var consumed = new com.moonligh.caseanalysis.service.caseanalysis.quality.AttachmentEvidenceCatalog()
                .fromSync(doc.getSync());
        assertEquals("a1", consumed.get(0).getAttachmentId());
        assertTrue(consumed.get(0).getFactIds().contains("f1"));
        String json = new com.fasterxml.jackson.databind.ObjectMapper()
                .findAndRegisterModules()
                .writeValueAsString(doc);
        assertTrue(json.contains("\"sync\""));
    }

    @Test
    void rejectsActiveSessionWithRunningErrorCode() {
        CaseAnalysisSessionDocument doc = CaseAnalysisSessionDocument.builder()
                .sessionId("sid")
                .inputRevision(1L)
                .status(com.moonligh.caseanalysis.domain.caseanalysis.enums.CaseAnalysisStatusEnum.RUNNING.getCode())
                .sync(new CaseSyncSnapshot())
                .build();
        when(repository.findById("sid")).thenReturn(Optional.of(doc));

        LegalAiException error = assertThrows(
                LegalAiException.class,
                () -> service.nextStep(req(CaseAnalysisNextStepAction.STEP1_NEXT, 1L, "a-running")));

        assertEquals("RUNNING", error.getErrorCode());
    }

    @Test
    void replayDoesNotWaitForLongRunningExecutor() throws Exception {
        CaseAnalysisSessionDocument doc = CaseAnalysisSessionDocument.builder()
                .sessionId("sid")
                .inputRevision(1L)
                .rowVersion(0)
                .sync(new CaseSyncSnapshot())
                .build();
        when(repository.findById("sid")).thenReturn(Optional.of(doc));
        CountDownLatch entered = new CountDownLatch(1);
        CountDownLatch release = new CountDownLatch(1);
        service = testService((sessionId, action, actionId, runId) -> {
                    starts.incrementAndGet();
                    entered.countDown();
                    release.await();
                    return new CaseAnalysisNextStepExecution("RUNNING");
                });
        NextStepReq request = req(CaseAnalysisNextStepAction.STEP1_NEXT, 1L, "a-long");
        ExecutorService pool = Executors.newSingleThreadExecutor();
        try {
            Future<NextStepRes> first = pool.submit(() -> service.nextStep(request));
            assertTrue(entered.await(1, java.util.concurrent.TimeUnit.SECONDS));

            NextStepRes replay = assertTimeoutPreemptively(
                    Duration.ofMillis(300), () -> service.nextStep(request));

            assertEquals("RUNNING", replay.getStatus());
            assertTrue(replay.isIdempotentReplay());
            assertEquals(1, starts.get());
            release.countDown();
            first.get();
        } finally {
            release.countDown();
            pool.shutdownNow();
        }
    }

    @Test
    void failedActionReplaysFailedStatusWithoutSecondExecution() {
        CaseAnalysisSessionDocument doc = CaseAnalysisSessionDocument.builder()
                .sessionId("sid")
                .inputRevision(1L)
                .rowVersion(0)
                .sync(new CaseSyncSnapshot())
                .build();
        when(repository.findById("sid")).thenReturn(Optional.of(doc));
        service = testService((sessionId, action, actionId, runId) -> {
                    starts.incrementAndGet();
                    throw new LegalAiException("RUNNING", "当前会话正在分析中");
                });
        NextStepReq request = req(CaseAnalysisNextStepAction.STEP1_NEXT, 1L, "a-failed");

        assertThrows(LegalAiException.class, () -> service.nextStep(request));
        NextStepRes replay = service.nextStep(request);

        assertEquals("FAILED", replay.getStatus());
        assertEquals("RUNNING", replay.getErrorCode());
        assertTrue(replay.isIdempotentReplay());
        assertEquals(1, starts.get());
    }

    @Test
    void failedActionUpdatesSessionAndNewActionIdCanRetry() {
        CaseAnalysisSessionDocument doc = CaseAnalysisSessionDocument.builder()
                .sessionId("sid")
                .inputRevision(1L)
                .rowVersion(0)
                .sync(new CaseSyncSnapshot())
                .build();
        when(repository.findById("sid")).thenReturn(Optional.of(doc));
        AtomicInteger attempts = new AtomicInteger();
        service = testService((sessionId, action, actionId, runId) -> {
                    if (attempts.incrementAndGet() == 1) {
                        throw new LegalAiException("P02_NOT_READY", "explicit gate");
                    }
                    return new CaseAnalysisNextStepExecution("RUNNING");
                });

        assertThrows(
                LegalAiException.class,
                () -> service.nextStep(req(CaseAnalysisNextStepAction.STEP1_NEXT, 1L, "failed-action")));
        assertEquals("FAILED", doc.getNextStepActionStatus());

        NextStepRes retry =
                service.nextStep(req(CaseAnalysisNextStepAction.STEP1_NEXT, 1L, "retry-action"));

        assertEquals("RUNNING", retry.getStatus());
        assertEquals("RUNNING", doc.getNextStepActionStatus());
        assertEquals(2, attempts.get());
    }

    @Test
    void asyncCompletionUpdatesClaimAndIdempotentReplay() {
        CaseAnalysisSessionDocument doc = CaseAnalysisSessionDocument.builder()
                .sessionId("sid")
                .inputRevision(1L)
                .rowVersion(0)
                .sync(new CaseSyncSnapshot())
                .build();
        when(repository.findById("sid")).thenReturn(Optional.of(doc));
        InMemoryCaseAnalysisActionIdempotencyStore store =
                new InMemoryCaseAnalysisActionIdempotencyStore();
        service = testService(
                store,
                (sessionId, action, actionId, runId) ->
                        new CaseAnalysisNextStepExecution("RUNNING"),
                ignored -> {});
        NextStepReq request =
                req(CaseAnalysisNextStepAction.STEP1_NEXT, 1L, "async-action");

        NextStepRes running = service.nextStep(request);
        service.completeAsyncAction("sid", "async-action", true, null, null);
        NextStepRes replay = service.nextStep(request);

        assertEquals("RUNNING", running.getStatus());
        assertEquals("SUCCEEDED", doc.getNextStepActionStatus());
        assertEquals("SUCCEEDED", replay.getStatus());
        assertTrue(replay.isIdempotentReplay());
    }

    @Test
    void staleRunningClaimIsRecycledAndCachedRecordBecomesFailed() {
        CaseAnalysisSessionDocument doc = CaseAnalysisSessionDocument.builder()
                .sessionId("sid")
                .inputRevision(1L)
                .rowVersion(0)
                .status(com.moonligh.caseanalysis.domain.caseanalysis.enums.CaseAnalysisStatusEnum.RUNNING.getCode())
                .sync(new CaseSyncSnapshot())
                .nextStepAction(CaseAnalysisNextStepAction.STEP1_NEXT)
                .nextStepActionRevision(1L)
                .nextStepActionId("stale-action")
                .nextStepActionStatus("RUNNING")
                .nextStepRunId("stale-run")
                .nextStepClaimedAtMs(1L)
                .build();
        when(repository.findById("sid")).thenReturn(Optional.of(doc));
        InMemoryCaseAnalysisActionIdempotencyStore store =
                new InMemoryCaseAnalysisActionIdempotencyStore();
        NextStepRes running = new NextStepRes();
        running.setSessionId("sid");
        running.setRevision(1L);
        running.setActionId("stale-action");
        running.setAction(CaseAnalysisNextStepAction.STEP1_NEXT);
        running.setRunId("stale-run");
        running.setStatus("RUNNING");
        store.claim(com.moonligh.caseanalysis.domain.caseanalysis.model.CaseAnalysisActionRecord.running(
                "sid",
                1L,
                "stale-action",
                CaseAnalysisNextStepAction.STEP1_NEXT,
                running,
                java.time.Instant.now()));
        service = testService(
                store,
                (sessionId, action, actionId, runId) -> new CaseAnalysisNextStepExecution("RUNNING"),
                ignored -> {});

        NextStepRes staleReplay =
                service.nextStep(req(CaseAnalysisNextStepAction.STEP1_NEXT, 1L, "stale-action"));

        assertEquals("FAILED", staleReplay.getStatus());
        assertEquals("STALE_RESULT", staleReplay.getErrorCode());

        NextStepRes retry =
                service.nextStep(req(CaseAnalysisNextStepAction.STEP1_NEXT, 1L, "fresh-action"));
        assertEquals("RUNNING", retry.getStatus());
    }

    @Test
    void staleClaimWithActiveNodeRunDoesNotRestoreSessionReady() {
        NodeRunRecord active = NodeRunRecord.builder()
                .runId("active-node")
                .promptNode("P03")
                .status("RUNNING")
                .startedAt(java.time.Instant.now().toString())
                .build();
        CaseAnalysisSessionDocument doc = CaseAnalysisSessionDocument.builder()
                .sessionId("sid")
                .inputRevision(1L)
                .rowVersion(0)
                .status(com.moonligh.caseanalysis.domain.caseanalysis.enums.CaseAnalysisStatusEnum.RUNNING.getCode())
                .sync(new CaseSyncSnapshot())
                .nodeRuns(List.of(active))
                .nextStepAction(CaseAnalysisNextStepAction.STEP1_NEXT)
                .nextStepActionRevision(1L)
                .nextStepActionId("stale-action")
                .nextStepActionStatus("RUNNING")
                .nextStepRunId("stale-run")
                .nextStepClaimedAtMs(1L)
                .build();
        when(repository.findById("sid")).thenReturn(Optional.of(doc));
        service = testService((sessionId, action, actionId, runId) ->
                new CaseAnalysisNextStepExecution("RUNNING"));

        LegalAiException error = assertThrows(
                LegalAiException.class,
                () -> service.nextStep(req(CaseAnalysisNextStepAction.STEP1_NEXT, 1L, "fresh-action")));

        assertEquals("RUNNING", error.getErrorCode());
        assertEquals(
                com.moonligh.caseanalysis.domain.caseanalysis.enums.CaseAnalysisStatusEnum.RUNNING.getCode(),
                doc.getStatus());
    }

    @Test
    void rejectsWhenAtomicRevisionClaimLosesRace() {
        CaseAnalysisSessionDocument doc = CaseAnalysisSessionDocument.builder()
                .sessionId("sid")
                .inputRevision(1L)
                .rowVersion(7)
                .sync(new CaseSyncSnapshot())
                .build();
        when(repository.findById("sid")).thenReturn(Optional.of(doc));
        when(repository.updateIfVersion(doc, 7)).thenReturn(false);

        LegalAiException error = assertThrows(
                LegalAiException.class,
                () -> service.nextStep(req(CaseAnalysisNextStepAction.STEP1_NEXT, 1L, "a-race")));

        assertEquals("REVISION_CONFLICT", error.getErrorCode());
        assertEquals(0, starts.get());
    }

    @Test
    void differentActionIdCannotStartSameActionRevisionTwice() {
        CaseAnalysisSessionDocument doc = CaseAnalysisSessionDocument.builder()
                .sessionId("sid")
                .inputRevision(1L)
                .rowVersion(0)
                .sync(new CaseSyncSnapshot())
                .nextStepAction(CaseAnalysisNextStepAction.STEP1_NEXT)
                .nextStepActionRevision(1L)
                .nextStepActionId("first-action")
                .nextStepActionStatus("RUNNING")
                .build();
        when(repository.findById("sid")).thenReturn(Optional.of(doc));

        LegalAiException error = assertThrows(
                LegalAiException.class,
                () -> service.nextStep(req(CaseAnalysisNextStepAction.STEP1_NEXT, 1L, "second-action")));

        assertEquals("RUNNING", error.getErrorCode());
        assertEquals(0, starts.get());
    }

    @Test
    void reconcilesStaleRunningStateBeforeRejectingRunning() {
        CaseAnalysisSessionDocument doc = CaseAnalysisSessionDocument.builder()
                .sessionId("sid")
                .inputRevision(1L)
                .rowVersion(0)
                .status(com.moonligh.caseanalysis.domain.caseanalysis.enums.CaseAnalysisStatusEnum.RUNNING.getCode())
                .sync(new CaseSyncSnapshot())
                .build();
        when(repository.findById("sid")).thenReturn(Optional.of(doc));
        AtomicInteger reconciles = new AtomicInteger();
        service = testService(
                new InMemoryCaseAnalysisActionIdempotencyStore(),
                (sessionId, action, actionId, runId) -> {
                    starts.incrementAndGet();
                    return new CaseAnalysisNextStepExecution("RUNNING");
                },
                current -> {
                    reconciles.incrementAndGet();
                    current.setStatus(
                            com.moonligh.caseanalysis.domain.caseanalysis.enums.CaseAnalysisStatusEnum.READY.getCode());
                });

        NextStepRes result =
                service.nextStep(req(CaseAnalysisNextStepAction.STEP1_NEXT, 1L, "a-reconciled"));

        assertEquals("RUNNING", result.getStatus());
        assertEquals(1, reconciles.get());
        assertEquals(1, starts.get());
    }

    private static NextStepReq req(CaseAnalysisNextStepAction action, long revision, String actionId) {
        NextStepReq req = new NextStepReq();
        req.setSessionId("sid");
        req.setExpectedRevision(revision);
        req.setActionId(actionId);
        req.setAction(action);
        return req;
    }

    private static NextStepReq step3Req(String sessionId, long revision, String actionId) {
        NextStepReq req = req(CaseAnalysisNextStepAction.STEP3_NEXT, revision, actionId);
        req.setSessionId(sessionId);
        return req;
    }

    private static CaseOrganizeSnapshot canonicalOrganize(String revision) {
        AnalysisProposition proposition = new AnalysisProposition();
        proposition.setPropositionId("P-1");
        proposition.setRevision(revision);
        proposition.setStatus(SupportStatus.SUPPORTED);
        AnalysisElement element = new AnalysisElement();
        element.setElementId("E-1");
        element.setRevision(revision);
        element.setSupportStatus(SupportStatus.SUPPORTED);
        CaseOrganizeSnapshot organize = new CaseOrganizeSnapshot();
        organize.setLedgerFactRevision(revision);
        organize.setPropositions(List.of(proposition));
        organize.setElements(List.of(element));
        return organize;
    }

    private static int occurrences(String value, String needle) {
        int count = 0;
        for (int at = 0; (at = value.indexOf(needle, at)) >= 0; at += needle.length()) count++;
        return count;
    }

    private CaseAnalysisNextStepService testService(CaseAnalysisNextStepActionExecutor executor) {
        return testService(new InMemoryCaseAnalysisActionIdempotencyStore(), executor, ignored -> {});
    }

    private CaseAnalysisNextStepService testService(
            CaseAnalysisActionIdempotencyStore store,
            CaseAnalysisNextStepActionExecutor executor,
            CaseAnalysisSessionStateReconciler reconciler) {
        StandaloneInputPackAssembler assembler = mock(StandaloneInputPackAssembler.class);
        P02ReadinessGate gate = mock(P02ReadinessGate.class);
        lenient().when(assembler.assemble(any())).thenAnswer(invocation -> {
            CaseAnalysisSessionDocument doc = invocation.getArgument(0);
            return new StandaloneInputPack(
                    doc.getSessionId(),
                    String.valueOf(doc.getInputRevision() == null ? 0 : doc.getInputRevision()),
                    java.time.Instant.now(),
                    "测试事件",
                    "测试重点",
                    "原告",
                    "请求裁判",
                    "CASE_READY",
                    List.of(),
                    List.of(),
                    List.of(),
                    List.of(),
                    List.of(),
                    List.of(),
                    List.of());
        });
        lenient().when(assembler.project(any())).thenAnswer(invocation -> {
            StandaloneInputPack pack = invocation.getArgument(0);
            CaseSyncSnapshot sync = new CaseSyncSnapshot();
            sync.setSummary(pack.summary());
            sync.setAnalysisFocus(pack.analysisFocus());
            sync.setOurRole(pack.ourRole());
            sync.setGoal(pack.goal());
            sync.setCourt(pack.court());
            sync.setJudge(pack.judge());
            return sync;
        });
        return new CaseAnalysisNextStepService(
                repository,
                new CaseAnalysisSessionRevisionService(),
                store,
                executor,
                reconciler,
                null,
                assembler,
                gate);
    }
}
