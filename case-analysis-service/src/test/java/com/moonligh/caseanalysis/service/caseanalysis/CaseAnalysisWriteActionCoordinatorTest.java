package com.moonligh.caseanalysis.service.caseanalysis;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.moonligh.caseanalysis.common.core.exception.LegalAiException;
import com.moonligh.caseanalysis.domain.caseanalysis.req.RevisionedActionReq;
import com.moonligh.caseanalysis.infra.caseanalysis.CaseAnalysisSessionDocument;
import com.moonligh.caseanalysis.infra.caseanalysis.CaseAnalysisSessionRepository;
import java.util.Map;
import java.util.Optional;
import java.time.Instant;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class CaseAnalysisWriteActionCoordinatorTest {
    private CaseAnalysisSessionRepository repository;
    private InMemoryCaseAnalysisWriteActionStore store;
    private CaseAnalysisWriteActionCoordinator coordinator;
    private CaseAnalysisSessionDocument doc;

    @BeforeEach
    void setUp() {
        repository = mock(CaseAnalysisSessionRepository.class);
        store = new InMemoryCaseAnalysisWriteActionStore();
        coordinator = new CaseAnalysisWriteActionCoordinator(
                repository, store, new ObjectMapper().findAndRegisterModules());
        doc = CaseAnalysisSessionDocument.builder()
                .sessionId("sid").inputRevision(3L).factRevision(4L).issueRevision(5L)
                .rowVersion(0).build();
        when(repository.findById("sid")).thenReturn(Optional.of(doc));
        when(repository.updateIfVersion(any(), anyInt())).thenReturn(true);
    }

    @Test
    void replaysPersistedResponseBeforeAdvancedRevisionValidation() {
        Req req = req(3L, "same-action", "payload");
        AtomicInteger calls = new AtomicInteger();
        Map<String, Object> first = coordinator.executePure(
                req, CaseAnalysisRevisionLayer.INPUT, "ATTACHMENT_REMOVE", req,
                true, Map.class, current -> {
                    calls.incrementAndGet();
                    return Map.of("value", "original");
                });
        doc.setInputRevision(9L);
        coordinator = new CaseAnalysisWriteActionCoordinator(
                repository, store, new ObjectMapper().findAndRegisterModules());

        Map<?, ?> replay = coordinator.executePure(
                req, CaseAnalysisRevisionLayer.INPUT, "ATTACHMENT_REMOVE", req,
                true, Map.class, current -> {
                    calls.incrementAndGet();
                    return Map.of("value", "wrong");
                });

        assertEquals(first, replay);
        assertEquals(1, calls.get());
    }

    @Test
    void rejectsOldRevisionBeforeClaimingNewAction() {
        LegalAiException error = assertThrows(
                LegalAiException.class,
                () -> coordinator.executePure(
                        req(2L, "old-page", "payload"),
                        CaseAnalysisRevisionLayer.INPUT, "OCR_REVISE",
                        req(2L, "old-page", "payload"),
                        true, Map.class, current -> Map.of("ok", true)));
        assertEquals("REVISION_CONFLICT", error.getErrorCode());
        assertTrue(store.find("sid", "old-page").isEmpty());
    }

    @Test
    void sameActionIdWithDifferentPayloadFailsClosed() {
        Req first = req(3L, "same-action", "first");
        coordinator.executePure(first, CaseAnalysisRevisionLayer.INPUT, "OCR_REVISE", first,
                true, Map.class, current -> Map.of("ok", true));

        LegalAiException error = assertThrows(
                LegalAiException.class,
                () -> coordinator.executePure(
                        req(3L, "same-action", "different"),
                        CaseAnalysisRevisionLayer.INPUT, "OCR_REVISE",
                        req(3L, "same-action", "different"),
                        true, Map.class, current -> Map.of("ok", false)));

        assertEquals("IDEMPOTENCY_CONFLICT", error.getErrorCode());
    }

    @Test
    void pureMutationRunsOnceAndConflictsWithoutBusinessCheckpoint() {
        when(repository.updateIfVersion(any(), anyInt())).thenReturn(false);
        AtomicInteger calls = new AtomicInteger();
        Req req = req(3L, "pure-cas-fail", "payload");

        LegalAiException error = assertThrows(LegalAiException.class, () ->
                coordinator.executePure(req, CaseAnalysisRevisionLayer.INPUT, "PURE_EDIT", req,
                        true, Map.class, current -> {
                            calls.incrementAndGet();
                            return Map.of("ok", true);
                        }));

        assertEquals("REVISION_CONFLICT", error.getErrorCode());
        assertEquals(1, calls.get());
        assertEquals("CONFLICT", store.find("sid", "pure-cas-fail").orElseThrow().status());
    }

    @Test
    void externalCheckpointResumeFinalizesWithoutRepeatingExternalCall() {
        Req req = req(3L, "external-resume", "payload");
        AtomicInteger externalCalls = new AtomicInteger();
        Map<?, ?> first = coordinator.executeExternal(
                req, CaseAnalysisRevisionLayer.INPUT, "OCR_CONFIRM", req, true,
                Map.class, Map.class,
                actionId -> {
                    externalCalls.incrementAndGet();
                    return Map.of("materialRevision", "m1");
                },
                (current, external) -> Map.of("materialRevision", external.get("materialRevision")));
        assertEquals("m1", first.get("materialRevision"));
        assertEquals(1, externalCalls.get());

        Map<?, ?> replay = coordinator.executeExternal(
                req, CaseAnalysisRevisionLayer.INPUT, "OCR_CONFIRM", req, true,
                Map.class, Map.class,
                actionId -> {
                    externalCalls.incrementAndGet();
                    return Map.of("materialRevision", "wrong");
                },
                (current, external) -> Map.of("materialRevision", external.get("materialRevision")));
        assertEquals("m1", replay.get("materialRevision"));
        assertEquals(1, externalCalls.get());
    }

    @Test
    void externalCasConflictNeverRepeatsSideEffect() {
        when(repository.updateIfVersion(any(), anyInt())).thenReturn(true, false);
        Req req = req(3L, "external-conflict", "payload");
        AtomicInteger externalCalls = new AtomicInteger();

        LegalAiException error = assertThrows(LegalAiException.class, () ->
                coordinator.executeExternal(
                        req, CaseAnalysisRevisionLayer.INPUT, "OCR_CONFIRM", req, true,
                        Map.class, Map.class,
                        actionId -> {
                            externalCalls.incrementAndGet();
                            return Map.of("materialRevision", "m1");
                        },
                        (current, external) -> Map.of("ok", true)));

        assertEquals("REVISION_CONFLICT", error.getErrorCode());
        assertEquals(1, externalCalls.get());
        assertEquals("CONFLICT", store.find("sid", "external-conflict").orElseThrow().status());
    }

    @Test
    void crashAfterSessionCasCompletesFromCheckpointWithoutExternalReplay() {
        FailCompleteOnceStore crashStore = new FailCompleteOnceStore();
        coordinator = new CaseAnalysisWriteActionCoordinator(
                repository, crashStore, new ObjectMapper().findAndRegisterModules());
        Req req = req(3L, "complete-crash", "payload");
        AtomicInteger externalCalls = new AtomicInteger();

        LegalAiException crash = assertThrows(LegalAiException.class, () ->
                coordinator.executeExternal(
                        req, CaseAnalysisRevisionLayer.INPUT, "OCR_CONFIRM", req, true,
                        Map.class, Map.class,
                        actionId -> {
                            externalCalls.incrementAndGet();
                            return Map.of("materialRevision", "m1");
                        },
                        (current, external) -> Map.of("ok", true)));
        assertEquals("ACTION_STATE_CONFLICT", crash.getErrorCode());

        Map<?, ?> replay = coordinator.executeExternal(
                req, CaseAnalysisRevisionLayer.INPUT, "OCR_CONFIRM", req, true,
                Map.class, Map.class,
                actionId -> {
                    externalCalls.incrementAndGet();
                    return Map.of("materialRevision", "wrong");
                },
                (current, external) -> Map.of("ok", false));
        assertEquals(Boolean.TRUE, replay.get("ok"));
        assertEquals(1, externalCalls.get());
    }

    private static Req req(long revision, String actionId, String value) {
        Req req = new Req();
        req.setSessionId("sid");
        req.setExpectedRevision(revision);
        req.setActionId(actionId);
        req.setValue(value);
        return req;
    }

    private static final class Req extends RevisionedActionReq {
        private String sessionId;
        private String value;
        public String getSessionId() { return sessionId; }
        public void setSessionId(String sessionId) { this.sessionId = sessionId; }
        public String getValue() { return value; }
        public void setValue(String value) { this.value = value; }
    }

    private static final class FailCompleteOnceStore implements CaseAnalysisWriteActionStore {
        private final InMemoryCaseAnalysisWriteActionStore delegate =
                new InMemoryCaseAnalysisWriteActionStore();
        private boolean fail = true;
        public Optional<CaseAnalysisWriteActionRecord> find(String sessionId, String actionId) {
            return delegate.find(sessionId, actionId);
        }
        public boolean claim(CaseAnalysisWriteActionRecord record) {
            return delegate.claim(record);
        }
        public boolean transition(
                String sessionId, String actionId, String expectedStatus, String nextStatus,
                String responseJson, String errorCode, String errorMessage, Instant updatedAt) {
            if (fail && "EXTERNAL_PREPARED".equals(expectedStatus) && "SUCCEEDED".equals(nextStatus)) {
                fail = false;
                return false;
            }
            return delegate.transition(sessionId, actionId, expectedStatus, nextStatus,
                    responseJson, errorCode, errorMessage, updatedAt);
        }
    }
}
