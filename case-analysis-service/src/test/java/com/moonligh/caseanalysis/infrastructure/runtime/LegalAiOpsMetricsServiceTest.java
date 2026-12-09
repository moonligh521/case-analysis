package com.moonligh.caseanalysis.infrastructure.runtime;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

class LegalAiOpsMetricsServiceTest {

    @Test
    void withoutJdbcReturnsUnavailableDashboard() {
        PlatformExecutionProperties props = new PlatformExecutionProperties();
        props.setReadEnabled(true);
        LegalAiOpsMetricsService service = new LegalAiOpsMetricsService((org.springframework.jdbc.core.JdbcTemplate) null, props);
        Map<String, Object> dash = service.dashboard("tenant-a");
        assertEquals(Boolean.FALSE, dash.get("available"));
        assertEquals(List.of("aggregate_id", "body", "user_text"), dash.get("forbiddenLabels"));
        assertTrue(String.valueOf(dash.get("labelsPolicy")).contains("aggregate_type"));
    }

    @Test
    void readDisabledBlocksDashboard() {
        PlatformExecutionProperties props = new PlatformExecutionProperties();
        props.setReadEnabled(false);
        LegalAiOpsMetricsService service = new LegalAiOpsMetricsService((org.springframework.jdbc.core.JdbcTemplate) null, props);
        assertThrows(IllegalStateException.class, () -> service.dashboard("tenant-a"));
    }
}
