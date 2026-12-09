package com.moonligh.caseanalysis.service.caseanalysis.retrieval;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.verify;

import com.moonligh.caseanalysis.domain.caseanalysis.model.StatuteResolutionTask;
import com.moonligh.caseanalysis.infra.caseanalysis.CaseAnalysisSessionDocument;
import com.moonligh.caseanalysis.infra.caseanalysis.CaseAnalysisSessionRepository;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class StatuteResolutionRepairSchedulerTest {

    @Mock
    private CaseAnalysisSessionRepository repository;
    @Mock
    private StatuteResolutionTaskRunner runner;

    @Test
    void enqueueSetsBackoffIdempotencyAndKeepsRetryPending() {
        StatuteResolutionRepairScheduler scheduler = new StatuteResolutionRepairScheduler(repository, runner);
        CaseAnalysisSessionDocument doc = new CaseAnalysisSessionDocument();
        StatuteResolutionTask task = new StatuteResolutionTask();
        task.setState("RETRY_PENDING");
        task.setLawName("中华人民共和国民法典");
        task.setPlanId("plan-1");
        task.setRetrievalRunId("rr-31");
        doc.setStatuteResolutionTasks(new ArrayList<>(List.of(task)));
        scheduler.enqueuePending(doc);
        assertEquals("RETRY_PENDING", task.getState());
        assertNotNull(task.getNextRetryAt());
        assertTrue(task.getNextRetryAt().isAfter(LocalDateTime.now().minusSeconds(1)));
        assertNotNull(task.getIdempotencyKey());
        assertTrue(task.getIdempotencyKey().contains("rr-31"));
    }

    @Test
    void dueRetryInvokesAsyncRunner() {
        StatuteResolutionRepairScheduler scheduler = new StatuteResolutionRepairScheduler(repository, runner);
        CaseAnalysisSessionDocument doc = new CaseAnalysisSessionDocument();
        doc.setSessionId("s1");
        StatuteResolutionTask task = new StatuteResolutionTask();
        task.setState("RETRY_PENDING");
        task.setAttempt(1);
        task.setMaxAttempts(2);
        task.setNextRetryAt(LocalDateTime.now().minusSeconds(1));
        task.setLawName("中华人民共和国民法典");
        doc.setStatuteResolutionTasks(List.of(task));
        org.mockito.Mockito.when(repository.list(50)).thenReturn(List.of(doc));
        assertEquals(1, scheduler.repairDueTasks());
        verify(runner).runPending(doc, true);
        verify(repository).update(doc);
    }
}
