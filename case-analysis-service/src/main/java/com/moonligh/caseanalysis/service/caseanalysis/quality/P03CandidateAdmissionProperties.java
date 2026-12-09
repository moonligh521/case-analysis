package com.moonligh.caseanalysis.service.caseanalysis.quality;

import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

@Data
@Component
@ConfigurationProperties(prefix = "legal-ai.p03.candidate-admission")
public class P03CandidateAdmissionProperties {

    /** 关闭时 Composer/Router 回退旧行为，但仍可 shadow 记录决策。 */
    private boolean enabled = true;

    private boolean shadowLogEnabled = false;

    private double summaryJaccardThreshold = 0.60;

    private double displayedFactJaccardThreshold = 0.60;
}
