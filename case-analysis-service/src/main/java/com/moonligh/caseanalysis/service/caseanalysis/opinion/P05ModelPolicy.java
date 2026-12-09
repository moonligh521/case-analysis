package com.moonligh.caseanalysis.service.caseanalysis.opinion;

import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

@Data
@Component
@ConfigurationProperties(prefix = "legal-ai.p05")
public class P05ModelPolicy {

    private boolean packetBuilderEnabled = true;
    private int maxOutputTokens = 1200;
    private int maxInputHanzi = 3200;
    private int maxBatches = 2;
    private int batchConcurrency = 2;
    /** 首包超时后取消并以等价模型单次重试（禁止双发）。 */
    private boolean failoverEnabled = true;
    /** 已验证的等价推理模型名；空则不 failover。 */
    private String failoverModel = "";
    /** 尚未获得首 token 的预算（毫秒），超时取消主调用。 */
    private long firstTokenTimeoutMs = 10_000L;
}
