package com.moonligh.caseanalysis.service.attachment;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

class AfterCommitTaskSchedulerTest {

    @AfterEach
    void clearSynchronization() {
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.clearSynchronization();
        }
    }

    @Test
    void transactionDoesNotScheduleBeforeCommitAndSchedulesOnceAfterCommit() {
        AtomicInteger scheduled = new AtomicInteger();
        TransactionSynchronizationManager.initSynchronization();

        AfterCommitTaskScheduler.schedule(scheduled::incrementAndGet, Runnable::run);
        assertEquals(0, scheduled.get());

        for (TransactionSynchronization synchronization
                : TransactionSynchronizationManager.getSynchronizations()) {
            synchronization.afterCommit();
            synchronization.afterCompletion(TransactionSynchronization.STATUS_COMMITTED);
        }
        assertEquals(1, scheduled.get());
    }

    @Test
    void rollbackDoesNotSchedule() {
        AtomicInteger scheduled = new AtomicInteger();
        TransactionSynchronizationManager.initSynchronization();

        AfterCommitTaskScheduler.schedule(scheduled::incrementAndGet, Runnable::run);
        for (TransactionSynchronization synchronization
                : TransactionSynchronizationManager.getSynchronizations()) {
            synchronization.afterCompletion(TransactionSynchronization.STATUS_ROLLED_BACK);
        }

        assertEquals(0, scheduled.get());
    }

    @Test
    void noTransactionSchedulesImmediately() {
        AtomicInteger scheduled = new AtomicInteger();

        AfterCommitTaskScheduler.schedule(scheduled::incrementAndGet, Runnable::run);

        assertEquals(1, scheduled.get());
    }
}
