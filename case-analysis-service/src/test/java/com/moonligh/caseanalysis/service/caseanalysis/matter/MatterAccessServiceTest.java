package com.moonligh.caseanalysis.service.caseanalysis.matter;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.moonligh.caseanalysis.domain.caseanalysis.matter.MatterRef;
import com.moonligh.caseanalysis.infra.caseanalysis.CaseAnalysisSessionDocument;
import org.junit.jupiter.api.Test;

class MatterAccessServiceTest {

    private final MatterAccessService access = new MatterAccessService();

    @Test
    void crossTenantIsNotFound() {
        MatterRef matter = MatterRef.of("tenant-a", "matter-1");
        IllegalArgumentException ex =
                assertThrows(IllegalArgumentException.class, () -> access.requireReadable(matter, "tenant-b"));
        assertTrue(ex.getMessage().contains(MatterAccessService.NOT_FOUND));
    }

    @Test
    void bareSessionWithoutMatterMismatch() {
        MatterRef matter = MatterRef.of("tenant-a", "matter-1");
        CaseAnalysisSessionDocument session = new CaseAnalysisSessionDocument();
        session.setSessionId("sess-1");
        session.setTenantId("tenant-a");
        IllegalArgumentException ex =
                assertThrows(IllegalArgumentException.class, () -> access.requireSession(matter, session));
        assertTrue(ex.getMessage().contains(MatterAccessService.NOT_FOUND));
    }

    @Test
    void legacySessionReadableOnlyViaLegacyMatter() {
        MatterRef legacy = MatterRef.legacy("tenant-a", "sess-1");
        CaseAnalysisSessionDocument session = new CaseAnalysisSessionDocument();
        session.setSessionId("sess-1");
        session.setTenantId("tenant-a");
        assertDoesNotThrow(() -> access.requireSession(legacy, session));
        assertThrows(IllegalArgumentException.class, () -> access.requireWritable(legacy, "tenant-a"));
    }

    @Test
    void assetMatterMismatchRejected() {
        MatterRef matter = MatterRef.of("tenant-a", "matter-1");
        IllegalArgumentException ex = assertThrows(
                IllegalArgumentException.class, () -> access.requireAsset(matter, "matter-other", "tenant-a"));
        assertTrue(ex.getMessage().contains(MatterAccessService.NOT_FOUND));
    }

    @Test
    void matchingSessionPasses() {
        MatterRef matter = MatterRef.of("tenant-a", "matter-1");
        CaseAnalysisSessionDocument session = new CaseAnalysisSessionDocument();
        session.setSessionId("sess-1");
        session.setTenantId("tenant-a");
        session.setMatterId("matter-1");
        assertDoesNotThrow(() -> access.requireSession(matter, session));
    }
}
