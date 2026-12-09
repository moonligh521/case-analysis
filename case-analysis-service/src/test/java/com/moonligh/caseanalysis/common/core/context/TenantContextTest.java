package com.moonligh.caseanalysis.common.core.context;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

class TenantContextTest {

    @AfterEach
    void clear() {
        TenantContext.clear();
    }

    @Test
    void currentIsEmptyWhenUnset() {
        TenantContext.Snapshot snapshot = TenantContext.current();
        assertNull(snapshot.tenantId());
        assertNull(snapshot.userId());
        assertNull(snapshot.traceId());
    }

    @Test
    void openReplacesCurrentSnapshot() {
        TenantContext.open(new TenantContext.Snapshot("t", "u", "tr", "CASE_ANALYSIS", "s"));
        assertEquals("t", TenantContext.current().tenantId());
        TenantContext.clear();
        assertNull(TenantContext.current().tenantId());
    }

    @Test
    void runWithRestoresPreviousSnapshot() {
        TenantContext.Snapshot outer =
                new TenantContext.Snapshot("t1", "u1", "trace-1", "CASE_ANALYSIS", "s1");
        TenantContext.Snapshot inner =
                new TenantContext.Snapshot("t2", "u2", "trace-2", "DRAFT", "s2");
        TenantContext.runWith(outer, () -> {
            assertEquals("t1", TenantContext.current().tenantId());
            TenantContext.runWith(inner, () -> assertEquals("t2", TenantContext.current().tenantId()));
            assertEquals("u1", TenantContext.current().userId());
            assertEquals("trace-1", TenantContext.current().traceId());
            return null;
        });
        assertNull(TenantContext.current().tenantId());
    }

    @Test
    void wrapPropagatesSnapshotToAnotherThread() throws Exception {
        TenantContext.Snapshot snapshot =
                new TenantContext.Snapshot("tenant-a", "user-a", "trace-a", null, null);
        String[] seen = new String[1];
        Thread worker = new Thread(TenantContext.wrap(snapshot, () -> seen[0] = TenantContext.current().tenantId()));
        worker.start();
        worker.join();
        assertEquals("tenant-a", seen[0]);
        assertNull(TenantContext.current().tenantId());
    }
}
