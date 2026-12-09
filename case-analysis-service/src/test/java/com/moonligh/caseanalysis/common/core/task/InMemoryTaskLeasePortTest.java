package com.moonligh.caseanalysis.common.core.task;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.Duration;
import org.junit.jupiter.api.Test;

class InMemoryTaskLeasePortTest {

    @Test
    void claimIsExclusiveUntilExpired() {
        InMemoryTaskLeasePort port = new InMemoryTaskLeasePort();
        assertTrue(port.claim("run-1", Duration.ofMinutes(20)));
        assertFalse(port.claim("run-1", Duration.ofMinutes(20)));
        port.complete("run-1");
        assertTrue(port.claim("run-1", Duration.ofMinutes(20)));
    }

    @Test
    void heartbeatPreventsRecovery() {
        InMemoryTaskLeasePort port = new InMemoryTaskLeasePort();
        port.claim("run-2", Duration.ofMillis(1));
        port.heartbeat("run-2", Duration.ofHours(1));
        assertEquals(0, port.recoverExpired());
        assertFalse(port.claim("run-2", Duration.ofMinutes(1)));
    }

    @Test
    void recoverExpiredReleasesStaleLease() throws InterruptedException {
        InMemoryTaskLeasePort port = new InMemoryTaskLeasePort();
        port.claim("run-3", Duration.ofMillis(1));
        Thread.sleep(5);
        assertEquals(1, port.recoverExpired());
        assertTrue(port.claim("run-3", Duration.ofMinutes(1)));
    }
}
