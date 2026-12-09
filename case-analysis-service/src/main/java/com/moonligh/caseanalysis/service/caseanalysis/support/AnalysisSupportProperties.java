package com.moonligh.caseanalysis.service.caseanalysis.support;

import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

/** 案情分析灰度：先写后读；p11-enforce 默认观察。 */
@Data
@Component
@ConfigurationProperties(prefix = "legal-ai.analysis")
public class AnalysisSupportProperties {

    private Matter matter = new Matter();
    private EvidenceAnchor evidenceAnchor = new EvidenceAnchor();
    private ClaimContract claimContract = new ClaimContract();
    private Platform platform = new Platform();

    @Data
    public static class Matter {
        private boolean required = true;
    }

    @Data
    public static class EvidenceAnchor {
        private boolean write = true;
    }

    @Data
    public static class ClaimContract {
        private boolean write = true;
        private boolean p11Enforce = false;
    }

    @Data
    public static class Platform {
        private boolean observationWrite = true;
        private boolean read = false;
    }
}
