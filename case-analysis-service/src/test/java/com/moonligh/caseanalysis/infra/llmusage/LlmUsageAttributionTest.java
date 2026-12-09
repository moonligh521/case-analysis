package com.moonligh.caseanalysis.infra.llmusage;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

import org.junit.jupiter.api.Test;

class LlmUsageAttributionTest {

    @Test
    void legacySessionFactoryStillWorks() {
        LlmUsageAttribution attr = LlmUsageAttribution.session("s1");
        assertEquals("s1", attr.sessionId());
        assertEquals("s1", attr.aggregateId());
        assertNull(attr.runId());
    }

    @Test
    void executionAttributionCarriesRunAndBundle() {
        LlmUsageAttribution attr = LlmUsageAttribution.fromExecution(
                "tenant-a", "CASE_ANALYSIS", "sess-1", "run-9", "ANALYSIS_P05", "bundle-1", "att-1");
        assertEquals("tenant-a", attr.tenantId());
        assertEquals("CASE_ANALYSIS", attr.aggregateType());
        assertEquals("run-9", attr.runId());
        assertEquals("ANALYSIS_P05", attr.stageCode());
        assertEquals("bundle-1", attr.releaseBundleId());
        assertEquals("att-1", attr.attachmentId());
    }
}
