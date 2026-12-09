package com.moonligh.caseanalysis.service.attachment;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.Test;

class ResumableUploadCompletionGateTest {

    @Test
    void sequentialRetryReturnsPersistedAttachmentWithoutRegisteringAgain() {
        ResumableUploadCompletionGate gate = new ResumableUploadCompletionGate();
        Map<String, String> persisted = new ConcurrentHashMap<>();
        AtomicInteger registrations = new AtomicInteger();

        String first = gate.complete(
                "upload-1",
                persisted::get,
                (id, value) -> persisted.put(id, value),
                () -> "attachment-" + registrations.incrementAndGet());
        String retry = gate.complete(
                "upload-1",
                persisted::get,
                (id, value) -> persisted.put(id, value),
                () -> "attachment-" + registrations.incrementAndGet());

        assertEquals("attachment-1", first);
        assertEquals(first, retry);
        assertEquals(1, registrations.get());
    }

    @Test
    void concurrentRetryRegistersExactlyOnce() throws Exception {
        ResumableUploadCompletionGate gate = new ResumableUploadCompletionGate();
        Map<String, String> persisted = new ConcurrentHashMap<>();
        AtomicInteger registrations = new AtomicInteger();
        CountDownLatch start = new CountDownLatch(1);
        var pool = Executors.newFixedThreadPool(8);
        List<java.util.concurrent.Future<String>> futures = new ArrayList<>();
        try {
            for (int i = 0; i < 16; i++) {
                futures.add(pool.submit(() -> {
                    start.await();
                    return gate.complete(
                            "upload-1",
                            persisted::get,
                            (id, value) -> persisted.put(id, value),
                            () -> "attachment-" + registrations.incrementAndGet());
                }));
            }
            start.countDown();
            for (var future : futures) assertEquals("attachment-1", future.get());
        } finally {
            pool.shutdownNow();
        }
        assertEquals(1, registrations.get());
    }

    @Test
    void persistenceFailurePropagatesAndRetryRunsCompletionAgain() {
        ResumableUploadCompletionGate gate = new ResumableUploadCompletionGate();
        Map<String, String> persisted = new ConcurrentHashMap<>();
        AtomicInteger registrations = new AtomicInteger();
        AtomicInteger writes = new AtomicInteger();

        assertThrows(IllegalStateException.class, () -> gate.complete(
                "upload-1",
                persisted::get,
                (id, value) -> {
                    if (writes.getAndIncrement() == 0) {
                        throw new IllegalStateException("database unavailable");
                    }
                    persisted.put(id, value);
                },
                () -> "attachment-" + registrations.incrementAndGet()));

        String retried = gate.complete(
                "upload-1",
                persisted::get,
                (id, value) -> persisted.put(id, value),
                () -> "attachment-" + registrations.incrementAndGet());

        assertEquals("attachment-2", retried);
        assertEquals(2, registrations.get());
    }
}
