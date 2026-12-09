package com.moonligh.caseanalysis.service.caseanalysis.research;

import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

/** Case-scoped online research budget; local catalog and frozen cache do not consume it. */
@Data
@Component
@ConfigurationProperties(prefix = "legal-ai.research")
public class ResearchExecutionProperties {
    private int maxOnlineMcpCalls = 64;
    private long minRemainingDeadlineMs = 5_000L;
    private long cacheTtlHours = 168L;

    public int effectiveMaxOnlineMcpCalls() {
        return Math.max(0, maxOnlineMcpCalls);
    }

    public long effectiveMinRemainingDeadlineMs() {
        return Math.max(0L, minRemainingDeadlineMs);
    }

    public long effectiveCacheTtlMs() {
        return Math.max(1L, cacheTtlHours) * 60L * 60L * 1000L;
    }
}
