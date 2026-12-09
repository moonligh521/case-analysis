package com.moonligh.caseanalysis.service.attachment;

import static org.junit.jupiter.api.Assertions.assertEquals;

import com.moonligh.caseanalysis.domain.document.enums.AttachmentExtractStatusEnum;
import com.moonligh.caseanalysis.infra.docparse.AttachmentMetaStore;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.Test;

class OcrAttachmentStatusPersistenceTest {

    @Test
    void restartWithEmptyMemoryPersistsTerminalStateAndDetailReadsIt() {
        DurableMetaStore durable = new DurableMetaStore();
        Map<String, AttachmentRecord> memory = new ConcurrentHashMap<>();
        memory.put("attachment-1", durable.record.get());
        memory.clear();

        OcrAttachmentStatusPersistence persistence = new OcrAttachmentStatusPersistence(durable);
        AttachmentRecord hydrated = persistence.persist("attachment-1", "SUCCEEDED", 20);

        assertEquals(AttachmentExtractStatusEnum.OK, hydrated.getExtractStatus());
        assertEquals(AttachmentExtractStatusEnum.OK,
                durable.findMeta("attachment-1").orElseThrow().getExtractStatus());
        assertEquals(0, memory.size(), "durable completion must not depend on the JVM store");
    }

    @Test
    void activeAggregateRemainsOcrPendingAndFailureMapsOnlyAfterTerminal() {
        DurableMetaStore active = new DurableMetaStore();
        new OcrAttachmentStatusPersistence(active).persist("attachment-1", "RUNNING", 20);
        assertEquals(AttachmentExtractStatusEnum.OCR_PENDING, active.record.get().getExtractStatus());

        DurableMetaStore failed = new DurableMetaStore();
        new OcrAttachmentStatusPersistence(failed).persist("attachment-1", "FAILED", 20);
        assertEquals(AttachmentExtractStatusEnum.FAILED, failed.record.get().getExtractStatus());
    }

    @Test
    void concurrentInstancesCannotDowngradeTerminalSuccess() throws Exception {
        DurableMetaStore sharedDatabase = new DurableMetaStore();
        OcrAttachmentStatusPersistence firstInstance = new OcrAttachmentStatusPersistence(sharedDatabase);
        OcrAttachmentStatusPersistence staleSecondInstance = new OcrAttachmentStatusPersistence(sharedDatabase);
        CountDownLatch start = new CountDownLatch(1);
        var pool = Executors.newFixedThreadPool(2);
        try {
            var success = pool.submit(() -> {
                start.await();
                return firstInstance.persist("attachment-1", "SUCCEEDED", 20);
            });
            var running = pool.submit(() -> {
                start.await();
                return staleSecondInstance.persist("attachment-1", "RUNNING", 20);
            });
            start.countDown();
            success.get();
            running.get();
        } finally {
            pool.shutdownNow();
        }

        assertEquals(AttachmentExtractStatusEnum.OK, sharedDatabase.record.get().getExtractStatus());
    }

    private static final class DurableMetaStore extends AttachmentMetaStore {
        private final AtomicReference<AttachmentRecord> record = new AtomicReference<>(
                AttachmentRecord.builder()
                        .attachmentId("attachment-1")
                        .fileName("案卷.pdf")
                        .extractStatus(AttachmentExtractStatusEnum.OCR_PENDING)
                        .recognizeDonePages(0)
                        .recognizeTotalPages(20)
                        .build());

        private DurableMetaStore() {
            super(null, null, null, null);
        }

        @Override
        public synchronized int updateOcrStatus(
                String attachmentId,
                AttachmentExtractStatusEnum status,
                String message,
                Integer donePages,
                Integer totalPages) {
            AttachmentRecord current = record.get();
            if (current.getExtractStatus() == AttachmentExtractStatusEnum.OK
                    || current.getExtractStatus() == AttachmentExtractStatusEnum.FAILED) {
                return 0;
            }
            current.setExtractStatus(status);
            current.setMessage(message);
            current.setRecognizeDonePages(donePages);
            current.setRecognizeTotalPages(totalPages);
            return 1;
        }

        @Override
        public Optional<AttachmentRecord> findMeta(String attachmentId) {
            return Optional.ofNullable(record.get());
        }
    }
}
