package com.moonligh.caseanalysis.service.caseanalysis.slo;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class StageDeadlineTest {

    @Test
    void queueExceededThrowsWithPhase() throws Exception {
        StageDeadline d = StageDeadline.start("s1", 1000, 40, 200, 800);
        Thread.sleep(60);
        DeadlineExceededException ex = assertThrows(DeadlineExceededException.class, d::assertQueueOk);
        assertEquals("QUEUE", ex.phase());
    }

    @Test
    void remainingGenerationRespectsTotal() {
        StageDeadline d = StageDeadline.start("s2", 100, 50, 50, 10_000);
        long rem = d.remainingGenerationMs();
        assertTrue(rem <= 100);
    }
}
