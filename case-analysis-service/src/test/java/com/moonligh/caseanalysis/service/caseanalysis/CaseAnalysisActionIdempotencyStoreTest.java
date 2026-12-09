package com.moonligh.caseanalysis.service.caseanalysis;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.moonligh.caseanalysis.domain.caseanalysis.enums.CaseAnalysisNextStepAction;
import com.moonligh.caseanalysis.domain.caseanalysis.model.CaseAnalysisActionRecord;
import com.moonligh.caseanalysis.domain.caseanalysis.res.NextStepRes;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import org.junit.jupiter.api.Test;

class CaseAnalysisActionIdempotencyStoreTest {

    @Test
    void claimsSameSessionRevisionAndActionIdOnlyOnceWithoutExecutingWork() {
        CaseAnalysisActionIdempotencyStore store = new InMemoryCaseAnalysisActionIdempotencyStore();

        assertTrue(store.claim(record("action-1", "run-1")));
        assertFalse(store.claim(record("action-1", "run-2")));
        assertEquals("run-1", store.find("sid", 3L, "action-1").orElseThrow().response().getRunId());
    }

    @Test
    void updatesRunningRecordToSucceeded() {
        CaseAnalysisActionIdempotencyStore store = new InMemoryCaseAnalysisActionIdempotencyStore();
        CaseAnalysisActionRecord running = record("action-1", "run-1");
        store.claim(running);

        store.update(running.complete("SUCCEEDED", running.response(), null, null, Instant.now()));

        assertEquals("SUCCEEDED", store.find("sid", 3L, "action-1").orElseThrow().status());
    }

    @Test
    void evictsExpiredRecordsAndBoundsSize() {
        MutableClock clock = new MutableClock(Instant.now());
        InMemoryCaseAnalysisActionIdempotencyStore store =
                new InMemoryCaseAnalysisActionIdempotencyStore(Duration.ofMinutes(5), 2, clock);
        store.claim(record("a-1", "run-1"));
        store.claim(record("a-2", "run-2"));
        store.claim(record("a-3", "run-3"));
        assertEquals(2, store.size());

        clock.advance(Duration.ofMinutes(6));

        assertTrue(store.find("sid", 3L, "a-2").isEmpty());
        assertEquals(0, store.size());
    }

    private static CaseAnalysisActionRecord record(String actionId, String runId) {
        NextStepRes response = new NextStepRes();
        response.setRunId(runId);
        return CaseAnalysisActionRecord.running(
                "sid", 3L, actionId, CaseAnalysisNextStepAction.STEP1_NEXT, response, Instant.now());
    }

    private static final class MutableClock extends Clock {
        private Instant instant;

        private MutableClock(Instant instant) {
            this.instant = instant;
        }

        private void advance(Duration duration) {
            instant = instant.plus(duration);
        }

        @Override
        public ZoneId getZone() {
            return ZoneId.of("UTC");
        }

        @Override
        public Clock withZone(ZoneId zone) {
            return this;
        }

        @Override
        public Instant instant() {
            return instant;
        }
    }
}
