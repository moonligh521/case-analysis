package com.moonligh.caseanalysis.analysis;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Map;
import org.junit.jupiter.api.Test;

class InMemoryCaseRunSchedulerTest {

    @Test
    void sameKeyDoesNotCreateASecondActiveRun() {
        InMemoryCaseRunScheduler scheduler = new InMemoryCaseRunScheduler();
        NodeRunCommand command = tab("sess-1", "P06", "tab=judgment", "fact-v1");
        String first = scheduler.enqueue(command);
        String second = scheduler.enqueue(command);
        assertEquals(first, second);
        assertEquals(1, scheduler.findBySession("sess-1").size());
        assertEquals("QUEUED", scheduler.findByRunId(first).orElseThrow().status());
    }

    @Test
    void claimIsExclusiveAndHeartbeatBlocksStaleRecovery() {
        MutableClock clock = MutableClock.epoch();
        InMemoryCaseRunScheduler scheduler = new InMemoryCaseRunScheduler(clock, Duration.ofMinutes(20));
        String runId = scheduler.enqueue(tab("sess-1", "P09", "tab=evidence", "fact-v1"));
        assertTrue(scheduler.claim(runId, Duration.ofMinutes(20)));
        assertFalse(scheduler.claim(runId, Duration.ofMinutes(20)));
        assertEquals("RUNNING", scheduler.findByRunId(runId).orElseThrow().status());

        clock.advance(Duration.ofMinutes(10));
        scheduler.heartbeat(runId);
        clock.advance(Duration.ofMinutes(15));
        assertEquals(0, scheduler.recoverExpiredRuns());
        assertEquals("RUNNING", scheduler.findByRunId(runId).orElseThrow().status());
    }

    @Test
    void expiredLeaseIsFailedStaleAndCanBeReclaimedByNewEnqueue() {
        MutableClock clock = MutableClock.epoch();
        InMemoryCaseRunScheduler scheduler = new InMemoryCaseRunScheduler(clock, Duration.ofMinutes(20));
        String stale = scheduler.enqueue(tab("sess-1", "P08", "tab=opinion", "fact-v1"));
        assertTrue(scheduler.claim(stale, Duration.ofMinutes(20)));
        clock.advance(Duration.ofMinutes(21));
        assertEquals(1, scheduler.recoverExpiredRuns());
        assertEquals("FAILED_STALE", scheduler.findByRunId(stale).orElseThrow().status());

        String next = scheduler.enqueue(tab("sess-1", "P08", "tab=opinion", "fact-v1"));
        assertNotEquals(stale, next);
        assertEquals("QUEUED", scheduler.findByRunId(next).orElseThrow().status());
    }

    @Test
    void newInputRevisionSupersedesOldActiveRun() {
        InMemoryCaseRunScheduler scheduler = new InMemoryCaseRunScheduler();
        String old = scheduler.enqueue(tab("sess-1", "P07", "tab=lawApply", "fact-v1"));
        String neu = scheduler.enqueue(tab("sess-1", "P07", "tab=lawApply", "fact-v2"));
        assertNotEquals(old, neu);
        assertEquals("SUPERSEDED", scheduler.findByRunId(old).orElseThrow().status());
        assertEquals("QUEUED", scheduler.findByRunId(neu).orElseThrow().status());
    }

    @Test
    void completeRecordsMetricsAndElapsedMs() {
        MutableClock clock = MutableClock.epoch();
        InMemoryCaseRunScheduler scheduler = new InMemoryCaseRunScheduler(clock, Duration.ofMinutes(20));
        String runId = scheduler.enqueue(tab("sess-1", "P06", "tab=judgment", "fact-v1"));
        scheduler.claim(runId, Duration.ofMinutes(20));
        clock.advance(Duration.ofSeconds(3));
        scheduler.complete(runId, RunOutcome.succeeded("out-1", Map.of("tab", "judgment")));
        CaseNodeRun done = scheduler.findByRunId(runId).orElseThrow();
        assertEquals("SUCCEEDED", done.status());
        assertEquals("out-1", done.outputRef());
        assertEquals(3000L, done.metrics().get("elapsedMs"));
        assertEquals("judgment", done.metrics().get("tab"));
    }

    private static NodeRunCommand tab(String sessionId, String node, String targetRef, String revision) {
        return new NodeRunCommand(sessionId, node, "TAB", targetRef, revision, null);
    }

    private static final class MutableClock extends Clock {
        private Instant instant;

        static MutableClock epoch() {
            return new MutableClock(Instant.EPOCH);
        }

        private MutableClock(Instant instant) {
            this.instant = instant;
        }

        void advance(Duration duration) {
            instant = instant.plus(duration);
        }

        @Override
        public ZoneOffset getZone() {
            return ZoneOffset.UTC;
        }

        @Override
        public Clock withZone(java.time.ZoneId zone) {
            return this;
        }

        @Override
        public Instant instant() {
            return instant;
        }
    }
}
