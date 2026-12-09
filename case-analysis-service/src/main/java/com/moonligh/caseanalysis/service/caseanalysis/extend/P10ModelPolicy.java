package com.moonligh.caseanalysis.service.caseanalysis.extend;

import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

@Data
@Component
@ConfigurationProperties(prefix = "legal-ai.p10")
public class P10ModelPolicy {

    /** 节点硬超时（毫秒），含 failover 总预算上限。 */
    private long hardTimeoutMs = 55_000L;
    /** 首包超时后取消并以等价模型单次重试。 */
    private boolean failoverEnabled = true;
    private String failoverModel = "";
    private long firstTokenTimeoutMs = 20_000L;
}
