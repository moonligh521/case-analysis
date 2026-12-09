package com.moonligh.caseanalysis.infra.llmusage;

import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * token 消耗记录（写入主库 legal_llm_token_usage）。
 */
@Data
@ConfigurationProperties(prefix = "legal-ai.llm-usage")
public class LlmUsageProperties {

    /** 是否启用 token 明细记录 */
    private boolean enabled = true;

    /** 队列容量；满则丢弃，绝不阻塞业务线程 */
    private int queueCapacity = 4096;

    /** 单批写入条数上限 */
    private int batchSize = 50;

    /** 丢弃告警最小间隔，避免刷屏 */
    private long dropWarnIntervalMs = 60000;
}
