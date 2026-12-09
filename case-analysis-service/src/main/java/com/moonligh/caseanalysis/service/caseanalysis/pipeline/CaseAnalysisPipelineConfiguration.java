package com.moonligh.caseanalysis.service.caseanalysis.pipeline;

import java.util.concurrent.ExecutorService;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * 案情分析流水线线程池：五结果并行 fork/join。
 */
@Configuration
public class CaseAnalysisPipelineConfiguration {

    public static final String RESULT_TAB_EXECUTOR = "caseAnalysisResultTabExecutor";

    /** ④法律意见：HTTP 立即返回，后台跑检索+五成果+质检 */
    public static final String STAGE_ASYNC_EXECUTOR = "caseAnalysisStageAsyncExecutor";

    @Bean
    public java.time.Clock caseAnalysisClock() {
        return java.time.Clock.systemUTC();
    }

    @Bean(name = STAGE_ASYNC_EXECUTOR, destroyMethod = "shutdown")
    public ExecutorService caseAnalysisStageAsyncExecutor() {
        AtomicInteger seq = new AtomicInteger();
        return new ThreadPoolExecutor(
                1,
                2,
                60L,
                TimeUnit.SECONDS,
                new LinkedBlockingQueue<>(8),
                r -> {
                    Thread t = new Thread(r, "ca-stage-async-" + seq.incrementAndGet());
                    t.setDaemon(true);
                    return t;
                },
                new ThreadPoolExecutor.AbortPolicy());
    }
}
