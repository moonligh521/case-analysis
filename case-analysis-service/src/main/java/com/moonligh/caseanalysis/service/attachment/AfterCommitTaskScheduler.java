package com.moonligh.caseanalysis.service.attachment;

import java.util.concurrent.Executor;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

final class AfterCommitTaskScheduler {
    private AfterCommitTaskScheduler() {}

    static void schedule(Runnable task, Executor executor) {
        if (!TransactionSynchronizationManager.isSynchronizationActive()) {
            executor.execute(task);
            return;
        }
        TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
            @Override
            public void afterCommit() {
                executor.execute(task);
            }
        });
    }
}
