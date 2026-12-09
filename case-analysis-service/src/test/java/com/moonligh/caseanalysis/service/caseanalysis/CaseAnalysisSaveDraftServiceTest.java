package com.moonligh.caseanalysis.service.caseanalysis;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.moonligh.caseanalysis.common.core.exception.LegalAiException;
import com.moonligh.caseanalysis.domain.caseanalysis.enterprise.CaseKnowledgeGraph;
import com.moonligh.caseanalysis.domain.caseanalysis.ledger.AnalysisIssue;
import com.moonligh.caseanalysis.domain.caseanalysis.model.CaseOrganizeSnapshot;
import com.moonligh.caseanalysis.domain.caseanalysis.model.CaseSyncSnapshot;
import com.moonligh.caseanalysis.domain.caseanalysis.req.SaveDraftReq;
import com.moonligh.caseanalysis.infra.caseanalysis.CaseAnalysisSessionDocument;
import com.moonligh.caseanalysis.infra.caseanalysis.CaseAnalysisSessionRepository;
import com.moonligh.caseanalysis.service.caseanalysis.enterprise.CaseKnowledgeProjector;
import com.moonligh.caseanalysis.service.caseanalysis.enterprise.ScenarioCapabilityRegistry;
import java.util.Map;
import java.util.Optional;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class CaseAnalysisSaveDraftServiceTest {

    private CaseAnalysisSessionRepository repository;
    private CaseAnalysisSupport support;
    private CaseCauseGate causeGate;
    private CaseKnowledgeProjector knowledgeProjector;
    private ScenarioCapabilityRegistry scenarioRegistry;
    private CanonicalIssueAnalysisService canonicalService;
    private CaseAnalysisSaveDraftService service;

    @BeforeEach
    void setUp() {
        repository = mock(CaseAnalysisSessionRepository.class);
        support = mock(CaseAnalysisSupport.class);
        causeGate = mock(CaseCauseGate.class);
        knowledgeProjector = mock(CaseKnowledgeProjector.class);
        scenarioRegistry = mock(ScenarioCapabilityRegistry.class);
        canonicalService = mock(CanonicalIssueAnalysisService.class);
        service = new CaseAnalysisSaveDraftService(
                repository,
                new CaseAnalysisSessionRevisionService(),
                new ObjectMapper(),
                support,
                causeGate,
                knowledgeProjector,
                scenarioRegistry,
                canonicalService,
                new CaseAnalysisWriteActionCoordinator(
                        repository, new InMemoryCaseAnalysisWriteActionStore(), new ObjectMapper()));
    }

    @Test
    void savesStep1InputWithoutRunningStageAndUsesOptimisticRowVersion() {
        CaseAnalysisSessionDocument doc = CaseAnalysisSessionDocument.builder()
                .sessionId("sid").inputRevision(4L).rowVersion(7).build();
        when(repository.findById("sid")).thenReturn(Optional.of(doc));
        when(repository.updateIfVersion(doc, 7)).thenReturn(true);
        SaveDraftReq req = request(1, 4L, Map.of(
                "summary", "案情",
                "ourRole", "原告代理人",
                "goal", "追偿",
                "event", "2025年到期",
                "selectedAttachments", java.util.List.of(Map.of("attachmentId", "a1", "fileName", "合同.pdf"))));

        service.save(req);

        assertEquals("原告代理人", doc.getSync().getOurRole());
        assertEquals("追偿", doc.getSync().getGoal());
        assertEquals("2025年到期", doc.getSync().getEvent());
        assertEquals("a1", doc.getSync().getSelectedAttachments().get(0).get("attachmentId"));
        verify(support).clearDownstream(doc, com.moonligh.caseanalysis.domain.caseanalysis.enums.CaseAnalysisStepEnum.SYNC);
        verify(repository).updateIfVersion(doc, 7);
    }

    @Test
    void identicalStep1PayloadIsHistoricalNoOpWithoutAnyMutation() {
        CaseSyncSnapshot sync = new CaseSyncSnapshot();
        sync.setSummary("案情");
        sync.setOurRole("原告代理人");
        sync.setGoal("追偿");
        sync.setEvent("2025年到期");
        sync.setSelectedAttachments(List.of(Map.of("attachmentId", "a1", "fileName", "合同.pdf")));
        CaseAnalysisSessionDocument doc = CaseAnalysisSessionDocument.builder()
                .sessionId("sid").inputRevision(4L).rowVersion(7).sync(sync).build();
        when(repository.findById("sid")).thenReturn(Optional.of(doc));
        when(repository.updateIfVersion(doc, 7)).thenReturn(true);
        SaveDraftReq req = request(1, 4L, Map.of(
                "summary", "案情",
                "ourRole", "原告代理人",
                "goal", "追偿",
                "event", "2025年到期",
                "selectedAttachments", List.of(Map.of("attachmentId", "a1", "fileName", "合同.pdf"))));
        req.setActionId("new-action-same-payload");

        service.save(req);

        verify(support, never()).clearDownstream(any(), any());
        verify(repository, never()).updateIfVersion(any(), any());
        assertEquals(null, doc.getLastDraftActionId());
    }

    @Test
    void rejectsStaleRevisionBeforeMutatingDraft() {
        CaseAnalysisSessionDocument doc = CaseAnalysisSessionDocument.builder()
                .sessionId("sid").factRevision(5L).rowVersion(2).build();
        when(repository.findById("sid")).thenReturn(Optional.of(doc));

        LegalAiException error = assertThrows(
                LegalAiException.class,
                () -> service.save(request(2, 4L, Map.of("causeOfAction", "买卖合同纠纷"))));

        assertEquals("REVISION_CONFLICT", error.getErrorCode());
        verify(repository, never()).updateIfVersion(any(), any());
    }

    @Test
    void safelyNormalizesStep2AndRebuildsKnowledgeGraph() {
        CaseAnalysisSessionDocument doc = CaseAnalysisSessionDocument.builder()
                .sessionId("sid").factRevision(5L).rowVersion(2).build();
        CaseOrganizeSnapshot normalized = new CaseOrganizeSnapshot();
        CaseKnowledgeGraph graph = new CaseKnowledgeGraph();
        when(repository.findById("sid")).thenReturn(Optional.of(doc));
        when(repository.updateIfVersion(doc, 2)).thenReturn(true);
        when(causeGate.normalize(any(), org.mockito.ArgumentMatchers.eq(true), any(), org.mockito.ArgumentMatchers.eq(false)))
                .thenReturn(normalized);
        when(knowledgeProjector.project("sid", null, normalized)).thenReturn(graph);

        service.save(request(2, 5L, Map.of("causeOfAction", "买卖合同纠纷")));

        assertEquals(normalized, doc.getOrganize());
        assertEquals(graph, doc.getKnowledgeGraph());
        verify(scenarioRegistry).enrich(graph);
        verify(support).clearDownstream(doc, com.moonligh.caseanalysis.domain.caseanalysis.enums.CaseAnalysisStepEnum.ORGANIZE);
    }

    @Test
    void reportsAtomicRowConflict() {
        CaseAnalysisSessionDocument doc = CaseAnalysisSessionDocument.builder()
                .sessionId("sid").inputRevision(1L).rowVersion(3).build();
        when(repository.findById("sid")).thenReturn(Optional.of(doc));
        when(repository.updateIfVersion(doc, 3)).thenReturn(false);

        LegalAiException error = assertThrows(
                LegalAiException.class,
                () -> service.save(request(1, 1L, Map.of("summary", "案情"))));

        assertEquals("REVISION_CONFLICT", error.getErrorCode());
    }

    @Test
    void sameDraftActionReportsActualIdempotentReplay() {
        CaseAnalysisSessionDocument doc = CaseAnalysisSessionDocument.builder()
                .sessionId("sid").inputRevision(1L).rowVersion(3).build();
        when(repository.findById("sid")).thenReturn(Optional.of(doc));
        when(repository.updateIfVersion(doc, 3)).thenReturn(true);
        SaveDraftReq req = request(1, 1L, Map.of("summary", "案情"));

        assertFalse(service.save(req));
        assertFalse(service.save(req));
    }

    @Test
    void appliesCanonicalStep3CommandsWithoutDroppingDisabledRows() {
        AnalysisIssue issue = new AnalysisIssue();
        issue.setIssueId("canonical-1");
        CaseAnalysisSessionDocument doc = CaseAnalysisSessionDocument.builder()
                .sessionId("sid")
                .issueRevision(3L)
                .rowVersion(9)
                .analysisIssues(List.of(issue))
                .build();
        when(repository.findById("sid")).thenReturn(Optional.of(doc));
        when(repository.updateIfVersion(doc, 9)).thenReturn(true);
        Map<String, Object> disabled = Map.of(
                "id", "display-1",
                "title", "付款争点",
                "canonicalIssueId", "canonical-1",
                "canonicalOperation", "DISABLE");

        service.save(request(3, 3L, Map.of("disputes", List.of(disabled))));

        verify(support).invalidateAfterDisputeRegen(doc);
        verify(canonicalService).rebindAfterRevisionAdvance(doc, "canonical-1");
        verify(canonicalService).applySavedDisputes(
                org.mockito.ArgumentMatchers.eq(doc),
                org.mockito.ArgumentMatchers.argThat(items ->
                        items.size() == 1 && "DISABLE".equals(items.get(0).getCanonicalOperation())));
        verify(repository).updateIfVersion(doc, 9);
    }

    private static SaveDraftReq request(int step, long revision, Map<String, Object> payload) {
        SaveDraftReq req = new SaveDraftReq();
        req.setSessionId("sid");
        req.setStep(step);
        req.setExpectedRevision(revision);
        req.setActionId("draft-action-1");
        req.setPayload(payload);
        return req;
    }
}
