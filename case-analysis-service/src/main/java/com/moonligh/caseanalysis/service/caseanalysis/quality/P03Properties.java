package com.moonligh.caseanalysis.service.caseanalysis.quality;

import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

@Data
@Component
@ConfigurationProperties(prefix = "legal-ai.p03")
public class P03Properties {

    private boolean v2Enabled = true;
    private boolean shadowEnabled = false;
    private int totalTimeoutSeconds = 660;
    private int mainCallTimeoutSeconds = 300;
    private int supplementCallTimeoutSeconds = 45;
    private int causeCallTimeoutSeconds = 20;
    private int maxModelAttempts = 2;
    private int maxNarrativeFacts = 30;
    private int maxSupplementFacts = 20;
    private int cacheTtlHours = 168;
    private boolean cacheWriteEnabled = true;
    private boolean cacheReadEnabled = true;
    private boolean asyncOrganizeEnabled = true;
}
