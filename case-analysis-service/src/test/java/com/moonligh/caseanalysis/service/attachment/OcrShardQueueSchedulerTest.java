package com.moonligh.caseanalysis.service.attachment;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.moonligh.caseanalysis.infra.docparse.LargeMaterialRuntimeRepository;
import java.util.List;
import java.util.concurrent.Executor;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.Test;

class OcrShardQueueSchedulerTest {

    @Test
    void rejectedExecutorLeavesDurableQueueRetryable() {
        LargeMaterialRuntimeRepository repository = mock(LargeMaterialRuntimeRepository.class);
        AtomicInteger runs = new AtomicInteger();
        OcrShardQueueScheduler rejected = new OcrShardQueueScheduler(
                repository,
                command -> { throw new RejectedExecutionException("full"); },
                item -> runs.incrementAndGet());

        assertFalse(rejected.kick(item()));
        assertEquals(0, runs.get());

        OcrShardQueueScheduler retry = new OcrShardQueueScheduler(repository, Runnable::run, ignored -> runs.incrementAndGet());
        assertTrue(retry.kick(item()));
        assertEquals(1, runs.get());
    }

    @Test
    void newInstanceReconcilesCommittedQueuedShardAfterRestart() {
        LargeMaterialRuntimeRepository repository = mock(LargeMaterialRuntimeRepository.class);
        when(repository.findRecoverableOcrAttachments(100)).thenReturn(List.of(item()));
        AtomicInteger runs = new AtomicInteger();

        OcrShardQueueScheduler restarted =
                new OcrShardQueueScheduler(repository, Runnable::run, ignored -> runs.incrementAndGet());

        assertEquals(1, restarted.reconcile(100));
        assertEquals(1, runs.get());
    }

    @Test
    void localInFlightGuardPreventsDuplicateConcurrentRunner() {
        LargeMaterialRuntimeRepository repository = mock(LargeMaterialRuntimeRepository.class);
        AtomicReference<Runnable> submitted = new AtomicReference<>();
        Executor holdingExecutor = submitted::set;
        AtomicInteger runs = new AtomicInteger();
        OcrShardQueueScheduler scheduler =
                new OcrShardQueueScheduler(repository, holdingExecutor, ignored -> runs.incrementAndGet());

        assertTrue(scheduler.kick(item()));
        assertFalse(scheduler.kick(item()));
        submitted.get().run();
        assertEquals(1, runs.get());
        assertTrue(scheduler.kick(item()));
    }

    private static LargeMaterialRuntimeRepository.OcrQueueItem item() {
        return new LargeMaterialRuntimeRepository.OcrQueueItem("attachment-1", "案卷.pdf", 20);
    }
}
