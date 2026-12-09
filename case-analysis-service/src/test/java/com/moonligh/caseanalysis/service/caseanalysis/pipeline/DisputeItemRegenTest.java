package com.moonligh.caseanalysis.service.caseanalysis.pipeline;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.moonligh.caseanalysis.domain.caseanalysis.enums.CaseAnalysisStatusEnum;
import com.moonligh.caseanalysis.domain.caseanalysis.enums.CaseAnalysisStepEnum;
import com.moonligh.caseanalysis.domain.caseanalysis.model.CaseDisputeItem;
import com.moonligh.caseanalysis.domain.caseanalysis.model.CaseAnalysisResults;
import com.moonligh.caseanalysis.domain.caseanalysis.model.CaseOrganizeSnapshot;
import com.moonligh.caseanalysis.domain.caseanalysis.req.DisputeItemRegenReq;
import com.moonligh.caseanalysis.domain.caseanalysis.req.DisputeItemStatusReq;
import com.moonligh.caseanalysis.domain.caseanalysis.res.DisputeItemRegenRes;
import com.moonligh.caseanalysis.domain.caseanalysis.res.DisputeItemStatusRes;
import com.moonligh.caseanalysis.infra.caeval.CaseAnalysisEvalReporter;
import com.moonligh.caseanalysis.infra.caseanalysis.CaseAnalysisSessionDocument;
import com.moonligh.caseanalysis.infra.caseanalysis.CaseAnalysisSessionRepository;
import com.moonligh.caseanalysis.infra.caseanalysis.CaseAnalysisSyncProperties;
import com.moonligh.caseanalysis.infra.export.DocxExportPort;
import com.moonligh.caseanalysis.infra.llmusage.CaseAnalysisSessionUsageSummary;
import com.moonligh.caseanalysis.infra.pkulaw.PkuLawProperties;
import com.moonligh.caseanalysis.service.caseanalysis.CaseAnalysisOrchestratorImpl;
import com.moonligh.caseanalysis.service.caseanalysis.CanonicalIssueAnalysisService;
import com.moonligh.caseanalysis.service.caseanalysis.CaseAnalysisSupport;
import com.moonligh.caseanalysis.service.caseanalysis.CaseCauseGate;
import com.moonligh.caseanalysis.service.caseanalysis.SyncPayloadAssembler;
import com.moonligh.caseanalysis.service.caseanalysis.enterprise.CaseKnowledgeProjector;
import com.moonligh.caseanalysis.service.caseanalysis.enterprise.ScenarioCapabilityRegistry;
import com.moonligh.caseanalysis.service.caseanalysis.retrieval.CaseQueryComposer;
import java.util.ArrayList;
import java.util.Optional;
import java.util.concurrent.ExecutorService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class DisputeItemRegenTest {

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

    private CaseAnalysisOrchestratorImpl orchestrator;

    @BeforeEach
    void setUp() {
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
                org.mockito.Mockito.mock(com.moonligh.caseanalysis.service.attachment.AttachmentService.class),
                org.mockito.Mockito.mock(com.moonligh.caseanalysis.service.caseanalysis.quality.CaseAnalysisRepairJobService.class));
        org.mockito.Mockito.lenient().when(repository.updateIfVersion(any(), anyInt())).thenReturn(true);
    }

    @Test
    void regenOneItemDoesNotClearOthers() {
        CaseAnalysisSessionDocument doc = sampleDocWithTwoReadyDisputes();
        CanonicalIssueAnalysisService canonical = org.mockito.Mockito.mock(CanonicalIssueAnalysisService.class);
        org.springframework.test.util.ReflectionTestUtils.setField(
                orchestrator, "canonicalIssueAnalysisService", canonical);
        find(doc, "d1").setCanonicalIssueId("issue-1");
        doc.setIssueRevision(4L);
        addCanonicalBacking(doc, "d1");
        doc.setDisputeRev(4L);
        doc.setResultsDisputeRev(4L);
        CaseAnalysisResults published = new CaseAnalysisResults();
        published.getOpinion().setTitle("published");
        CaseAnalysisResults previous = new CaseAnalysisResults();
        previous.getOpinion().setTitle("previous");
        doc.setResults(published);
        doc.setPreviousResults(previous);
        doc.setResultVersion(7);
        when(repository.findById("sid")).thenReturn(Optional.of(doc));
        doAnswer(inv -> {
            inv.getArgument(0, Runnable.class).run();
            return null;
        }).when(stageAsyncExecutor).execute(any());

        when(disputeStage.elaborateSingle(any(), eq(find(doc, "d1")))).thenAnswer(inv -> {
            CaseDisputeItem focus = inv.getArgument(1);
            CaseDisputeItem updated = new CaseDisputeItem();
            updated.setId(focus.getId());
            updated.setTitle(focus.getTitle());
            updated.setElaboration("new d1 elaboration");
            updated.setRetrievalQuery(focus.getRetrievalQuery());
            return updated;
        });

        DisputeItemRegenReq req = new DisputeItemRegenReq();
        req.setSessionId("sid");
        req.setDisputeId("d1");
        req.setExpectedRevision(doc.getIssueRevision() == null ? 0L : doc.getIssueRevision());
        req.setActionId("regen-1");

        DisputeItemRegenRes res = orchestrator.regenDisputeItem(req);
        assertEquals("GENERATING", res.getDescriptionStatus());
        assertEquals("d1", res.getDisputeId());
        assertTrue(res.getRunId() != null && !res.getRunId().isBlank());

        ArgumentCaptor<CaseAnalysisSessionDocument> captor =
                ArgumentCaptor.forClass(CaseAnalysisSessionDocument.class);
        verify(repository, org.mockito.Mockito.atLeastOnce()).updateIfVersion(captor.capture(), eq(0));
        CaseAnalysisSessionDocument saved = captor.getAllValues().get(captor.getAllValues().size() - 1);
        assertEquals("new d1 elaboration", find(saved, "d1").getElaboration());
        assertEquals("READY", find(saved, "d1").getDescriptionStatus());
        assertEquals("old d2 elaboration", find(saved, "d2").getElaboration());
        assertEquals("READY", find(saved, "d2").getDescriptionStatus());
        assertEquals(5L, saved.getIssueRevision());
        assertEquals(5L, saved.getDisputeRev());
        assertEquals(published, saved.getResults());
        assertEquals(previous, saved.getPreviousResults());
        assertEquals(7, saved.getResultVersion());
        assertTrue(!saved.getDisputeRev().equals(saved.getResultsDisputeRev()));
        verify(canonical).rebindAfterRevisionAdvance(saved, "issue-d1");
    }

    @Test
    void regenFailsWhenElaborationBlank() {
        CaseAnalysisSessionDocument doc = sampleDocWithTwoReadyDisputes();
        addCanonicalBacking(doc, "d1");
        when(repository.findById("sid")).thenReturn(Optional.of(doc));
        doAnswer(inv -> {
            inv.getArgument(0, Runnable.class).run();
            return null;
        }).when(stageAsyncExecutor).execute(any());

        when(disputeStage.elaborateSingle(any(), eq(find(doc, "d1")))).thenAnswer(inv -> {
            CaseDisputeItem focus = inv.getArgument(1);
            CaseDisputeItem updated = new CaseDisputeItem();
            updated.setId(focus.getId());
            updated.setTitle(focus.getTitle());
            updated.setElaboration("");
            return updated;
        });

        DisputeItemRegenReq req = new DisputeItemRegenReq();
        req.setSessionId("sid");
        req.setDisputeId("d1");
        req.setExpectedRevision(doc.getIssueRevision() == null ? 0L : doc.getIssueRevision());
        req.setActionId("regen-2");

        orchestrator.regenDisputeItem(req);

        ArgumentCaptor<CaseAnalysisSessionDocument> captor =
                ArgumentCaptor.forClass(CaseAnalysisSessionDocument.class);
        verify(repository, org.mockito.Mockito.atLeastOnce())
                .updateIfVersion(captor.capture(), anyInt());
        CaseAnalysisSessionDocument saved = captor.getAllValues().get(captor.getAllValues().size() - 1);
        assertEquals("FAILED", find(saved, "d1").getDescriptionStatus());
        assertEquals("阐述生成失败，请重试", find(saved, "d1").getDescriptionMessage());
        assertEquals("old d1 elaboration", find(saved, "d1").getElaboration());
    }

    @Test
    void regenWithoutCanonicalBackingFailsBeforeRevisionAdvance() {
        CaseAnalysisSessionDocument doc = sampleDocWithTwoReadyDisputes();
        doc.setIssueRevision(6L);
        when(repository.findById("sid")).thenReturn(Optional.of(doc));
        DisputeItemRegenReq req = new DisputeItemRegenReq();
        req.setSessionId("sid");
        req.setDisputeId("d1");
        req.setExpectedRevision(6L);
        req.setActionId("regen-3");

        IllegalStateException failure = assertThrows(
                IllegalStateException.class, () -> orchestrator.regenDisputeItem(req));

        assertTrue(failure.getMessage().contains("P05_NOT_READY"));
        assertEquals(6L, doc.getIssueRevision());
        verify(stageAsyncExecutor, org.mockito.Mockito.never()).execute(any());
    }

    @Test
    void researchJitterDuringRebindDoesNotPersistHalfAdvancedCanonicalState() {
        CaseAnalysisSessionDocument doc = sampleDocWithTwoReadyDisputes();
        doc.setIssueRevision(4L);
        addCanonicalBacking(doc, "d1");
        CanonicalIssueAnalysisService canonical = org.mockito.Mockito.mock(CanonicalIssueAnalysisService.class);
        org.springframework.test.util.ReflectionTestUtils.setField(
                orchestrator, "canonicalIssueAnalysisService", canonical);
        when(repository.findById("sid")).thenReturn(Optional.of(doc));
        when(repository.updateIfVersion(any(), anyInt())).thenReturn(true);
        doAnswer(inv -> {
            inv.getArgument(0, Runnable.class).run();
            return null;
        }).when(stageAsyncExecutor).execute(any());
        when(disputeStage.elaborateSingle(any(), any())).thenReturn(dispute("d1", "new"));
        org.mockito.Mockito.doThrow(new IllegalStateException("MCP jitter"))
                .when(canonical).rebindAfterRevisionAdvance(any(), eq("issue-d1"));
        DisputeItemRegenReq req = new DisputeItemRegenReq();
        req.setSessionId("sid");
        req.setDisputeId("d1");
        req.setExpectedRevision(doc.getIssueRevision() == null ? 0L : doc.getIssueRevision());
        req.setActionId("regen-4");

        orchestrator.regenDisputeItem(req);

        assertEquals(4L, doc.getIssueRevision());
        assertTrue(doc.getAnalysisIssues().stream().allMatch(issue -> "4".equals(issue.getRevision())));
        assertTrue(doc.getIssueConclusions().stream().allMatch(conclusion -> "4".equals(conclusion.getRevision())));
        assertEquals("FAILED", find(doc, "d1").getDescriptionStatus());
    }

    @Test
    void regenRejectedWhenSessionRunning() {
        CaseAnalysisSessionDocument doc = sampleDocWithTwoReadyDisputes();
        doc.setStatus(CaseAnalysisStatusEnum.RUNNING.getCode());
        when(repository.findById("sid")).thenReturn(Optional.of(doc));

        DisputeItemRegenReq req = new DisputeItemRegenReq();
        req.setSessionId("sid");
        req.setDisputeId("d1");
        req.setExpectedRevision(doc.getIssueRevision() == null ? 0L : doc.getIssueRevision());
        req.setActionId("regen-5");

        com.moonligh.caseanalysis.common.core.exception.LegalAiException ex =
                assertThrows(
                        com.moonligh.caseanalysis.common.core.exception.LegalAiException.class,
                        () -> orchestrator.regenDisputeItem(req));
        assertEquals("RUNNING", ex.getErrorCode());
    }

    @Test
    void regenRejectedWhenAnotherItemGenerating() {
        CaseAnalysisSessionDocument doc = sampleDocWithTwoReadyDisputes();
        find(doc, "d2").setDescriptionStatus("GENERATING");
        when(repository.findById("sid")).thenReturn(Optional.of(doc));

        DisputeItemRegenReq req = new DisputeItemRegenReq();
        req.setSessionId("sid");
        req.setDisputeId("d1");
        req.setExpectedRevision(doc.getIssueRevision() == null ? 0L : doc.getIssueRevision());
        req.setActionId("regen-6");

        IllegalStateException ex =
                assertThrows(IllegalStateException.class, () -> orchestrator.regenDisputeItem(req));
        assertTrue(ex.getMessage().contains("正在重新生成"));
    }

    @Test
    void disputeItemStatusReturnsCurrentFields() {
        CaseAnalysisSessionDocument doc = sampleDocWithTwoReadyDisputes();
        find(doc, "d1").setDescriptionStatus("READY");
        find(doc, "d1").setElaboration("elab1");
        when(repository.findById("sid")).thenReturn(Optional.of(doc));

        DisputeItemStatusReq req = new DisputeItemStatusReq();
        req.setSessionId("sid");
        req.setDisputeId("d1");

        DisputeItemStatusRes res = orchestrator.disputeItemStatus(req);
        assertEquals("d1", res.getDisputeId());
        assertEquals("READY", res.getDescriptionStatus());
        assertEquals("elab1", res.getElaboration());
        assertThat(res.getRetryable()).isFalse();
    }

    private static CaseAnalysisSessionDocument sampleDocWithTwoReadyDisputes() {
        CaseOrganizeSnapshot organize = new CaseOrganizeSnapshot();
        organize.setCauseOfAction("合同纠纷");
        CaseDisputeItem d1 = new CaseDisputeItem();
        d1.setId("d1");
        d1.setTitle("焦点一");
        d1.setElaboration("old d1 elaboration");
        d1.setDescriptionStatus("READY");
        CaseDisputeItem d2 = new CaseDisputeItem();
        d2.setId("d2");
        d2.setTitle("焦点二");
        d2.setElaboration("old d2 elaboration");
        d2.setDescriptionStatus("READY");
        return CaseAnalysisSessionDocument.builder()
                .sessionId("sid")
                .step(CaseAnalysisStepEnum.DISPUTE.getCode())
                .status(CaseAnalysisStatusEnum.READY.getCode())
                .organize(organize)
                .disputes(new ArrayList<>(java.util.List.of(d1, d2)))
                .build();
    }

    private static CaseDisputeItem find(CaseAnalysisSessionDocument doc, String id) {
        for (CaseDisputeItem item : doc.getDisputes()) {
            if (id.equals(item.getId())) {
                return item;
            }
        }
        throw new IllegalArgumentException("missing " + id);
    }

    private static CaseDisputeItem dispute(String id, String elaboration) {
        CaseDisputeItem item = new CaseDisputeItem();
        item.setId(id);
        item.setElaboration(elaboration);
        return item;
    }

    private static void addCanonicalBacking(CaseAnalysisSessionDocument doc, String disputeId) {
        CaseDisputeItem dispute = find(doc, disputeId);
        dispute.setCanonicalIssueId("issue-" + disputeId);
        String revision = String.valueOf(doc.getIssueRevision() == null ? 0L : doc.getIssueRevision());
        var issue = new com.moonligh.caseanalysis.domain.caseanalysis.ledger.AnalysisIssue();
        issue.setIssueId(dispute.getCanonicalIssueId());
        issue.setStatus(com.moonligh.caseanalysis.domain.caseanalysis.ledger.AnalysisIssue.Status.ACTIVE);
        issue.setRevision(revision);
        var conclusion = new com.moonligh.caseanalysis.domain.caseanalysis.ledger.IssueConclusion();
        conclusion.setIssueId(dispute.getCanonicalIssueId());
        conclusion.setRevision(revision);
        doc.setAnalysisIssues(new java.util.ArrayList<>(java.util.List.of(issue)));
        doc.setIssueConclusions(new java.util.ArrayList<>(java.util.List.of(conclusion)));
    }
}
