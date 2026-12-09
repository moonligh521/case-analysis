package com.moonligh.caseanalysis.infra.llmusage;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.util.concurrent.Callable;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

class LlmUsageScopeTest {

    @AfterEach
    void clear() {
        LlmUsageScope.clear();
    }

    @Test
    void currentIsEmptyOutsideScope() {
        LlmUsageAttribution a = LlmUsageScope.current();
        assertNull(a.sessionId());
        assertNull(a.attachmentId());
    }

    @Test
    void runWithExposesAttributionAndRestoresAfter() {
        LlmUsageScope.runWith(LlmUsageAttribution.session("s1"), () -> {
            assertEquals("s1", LlmUsageScope.current().sessionId());
            return null;
        });
        assertNull(LlmUsageScope.current().sessionId());
    }

    @Test
    void runWithRestoresPreviousOnException() {
        LlmUsageScope.runWith(LlmUsageAttribution.session("outer"), () -> {
            assertThrows(IllegalStateException.class, () ->
                    LlmUsageScope.runWith(LlmUsageAttribution.session("inner"), () -> {
                        throw new IllegalStateException("boom");
                    }));
            assertEquals("outer", LlmUsageScope.current().sessionId());
            return null;
        });
        assertNull(LlmUsageScope.current().sessionId());
    }

    @Test
    void wrapPropagatesAcrossThreadPool() throws Exception {
        ExecutorService pool = Executors.newSingleThreadExecutor();
        try {
            AtomicReference<String> seen = new AtomicReference<>();
            LlmUsageScope.runWith(LlmUsageAttribution.session("s-pool"), () -> {
                Runnable wrapped = LlmUsageScope.wrap(() ->
                        seen.set(LlmUsageScope.current().sessionId()));
                Future<?> f = pool.submit(wrapped);
                try {
                    f.get(2, TimeUnit.SECONDS);
                } catch (Exception e) {
                    throw new RuntimeException(e);
                }
                return null;
            });
            assertEquals("s-pool", seen.get());
        } finally {
            pool.shutdownNow();
        }
    }

    @Test
    void wrapCallablePropagatesAttachment() throws Exception {
        ExecutorService pool = Executors.newSingleThreadExecutor();
        try {
            Callable<String> inner = () -> LlmUsageScope.current().attachmentId();
            Future<String> f = LlmUsageScope.runWith(
                    LlmUsageAttribution.attachment("att-9"),
                    () -> pool.submit(LlmUsageScope.wrap(inner)));
            assertEquals("att-9", f.get(2, TimeUnit.SECONDS));
        } finally {
            pool.shutdownNow();
        }
    }

    @Test
    void attachmentScopeMergePreservesExistingSessionId() {
        LlmUsageScope.runWith(LlmUsageAttribution.session("s1"), () -> {
            LlmUsageAttribution cur = LlmUsageScope.current();
            LlmUsageScope.runWith(LlmUsageAttribution.of(cur.sessionId(), "att-1"), () -> {
                assertEquals("s1", LlmUsageScope.current().sessionId());
                assertEquals("att-1", LlmUsageScope.current().attachmentId());
                return null;
            });
            return null;
        });
    }

    @Test
    void unwrappedPoolTaskDoesNotSeeCallerScope() throws Exception {
        ExecutorService pool = Executors.newSingleThreadExecutor();
        try {
            AtomicReference<String> seen = new AtomicReference<>("unset");
            LlmUsageScope.runWith(LlmUsageAttribution.session("s-lost"), () -> {
                Future<?> f = pool.submit(() ->
                        seen.set(LlmUsageScope.current().sessionId()));
                try {
                    f.get(2, TimeUnit.SECONDS);
                } catch (Exception e) {
                    throw new RuntimeException(e);
                }
                return null;
            });
            assertNull(seen.get(), "未包装的任务不得读到调用方 scope");
        } finally {
            pool.shutdownNow();
        }
    }
}
