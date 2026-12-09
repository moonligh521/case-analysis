package com.moonligh.caseanalysis.service.attachment;

import com.moonligh.caseanalysis.infra.docparse.LargeMaterialRuntimeRepository;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.Executor;
import java.util.function.Consumer;
import lombok.extern.log4j.Log4j2;

/**
 * Dispatches durable OCR shard queues. Database shard claim/lease is the cross-instance lock;
 * this class only suppresses duplicate runners inside one JVM.
 */
@Log4j2
final class OcrShardQueueScheduler {
    private final LargeMaterialRuntimeRepository repository;
    private final Executor executor;
    private final Consumer<LargeMaterialRuntimeRepository.OcrQueueItem> runner;
    private final ConcurrentHashMap<String, Boolean> inFlight = new ConcurrentHashMap<>();

    OcrShardQueueScheduler(
            LargeMaterialRuntimeRepository repository,
            Executor executor,
            Consumer<LargeMaterialRuntimeRepository.OcrQueueItem> runner) {
        this.repository = repository;
        this.executor = executor;
        this.runner = runner;
    }

    void kickAfterCommit(LargeMaterialRuntimeRepository.OcrQueueItem item) {
        AfterCommitTaskScheduler.schedule(() -> kick(item), Runnable::run);
    }

    boolean kick(LargeMaterialRuntimeRepository.OcrQueueItem item) {
        if (item == null || inFlight.putIfAbsent(item.attachmentId(), Boolean.TRUE) != null) {
            return false;
        }
        try {
            executor.execute(() -> {
                try {
                    runner.accept(item);
                } finally {
                    inFlight.remove(item.attachmentId());
                }
            });
            return true;
        } catch (RuntimeException rejected) {
            inFlight.remove(item.attachmentId());
            log.warn(
                    "OCR durable queue kick rejected; shards remain QUEUED attachmentId={}, message={}",
                    item.attachmentId(),
                    rejected.getMessage());
            return false;
        }
    }

    int reconcile(int limit) {
        int scheduled = 0;
        for (LargeMaterialRuntimeRepository.OcrQueueItem item
                : repository.findRecoverableOcrAttachments(limit)) {
            if (kick(item)) {
                scheduled++;
            }
        }
        return scheduled;
    }
}
