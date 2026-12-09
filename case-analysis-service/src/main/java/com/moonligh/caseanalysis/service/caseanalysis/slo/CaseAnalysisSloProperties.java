package com.moonligh.caseanalysis.service.caseanalysis.slo;

import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

@Data
@Component
@ConfigurationProperties(prefix = "legal-ai.case-analysis.slo")
public class CaseAnalysisSloProperties {

    private boolean stageDeadlineEnabled = true;
    private long organizeTotalMs = 150_000L;
    private long disputeTotalMs = 90_000L;
    private long resultsTotalMs = 150_000L;
    private long p05QueueMs = 10_000L;
    private long p05FirstTokenMs = 10_000L;
    private long p05GenerationMs = 45_000L;
    /** 成果 tab 同时 LLM 上限 */
    private int resultsMaxConcurrent = 3;
    /** fork 前精确取条等待窗口（毫秒） */
    private long p07PreWindowMs = 20_000L;
    /** 获取成果并发许可的最长等待 */
    private long resultsAcquireTimeoutMs = 30_000L;
}
