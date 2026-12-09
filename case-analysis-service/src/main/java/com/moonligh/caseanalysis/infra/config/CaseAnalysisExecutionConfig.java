package com.moonligh.caseanalysis.infra.config;

import com.moonligh.caseanalysis.service.caseanalysis.pipeline.CaseAnalysisPipelineConfiguration;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * 案情分析按阶段隔离的专用线程池，避免 OCR 长任务饿死 P06–P11。
 */
@Configuration
public class CaseAnalysisExecutionConfig {

    public static final String OCR = "caseOcrExecutor";
    public static final String SUMMARY = "caseSummaryExecutor";
    public static final String RESULT = "caseResultExecutor";

    @Bean(name = OCR, destroyMethod = "shutdown")
    public ExecutorService caseOcrExecutor() {
        return pool(4, 8, 100, "ca-ocr-");
    }

    @Bean(name = SUMMARY, destroyMethod = "shutdown")
    public ExecutorService caseSummaryExecutor() {
        return pool(4, 8, 100, "ca-summary-");
    }

    @Bean(name = {RESULT, CaseAnalysisPipelineConfiguration.RESULT_TAB_EXECUTOR}, destroyMethod = "shutdown")
    public ExecutorService caseResultExecutor() {
        return pool(8, 16, 200, "ca-result-");
    }

    private static ExecutorService pool(int core, int max, int queue, String prefix) {
        AtomicInteger seq = new AtomicInteger();
        return new ThreadPoolExecutor(
                core,
                max,
                60L,
                TimeUnit.SECONDS,
                new LinkedBlockingQueue<>(queue),
                r -> {
                    Thread t = new Thread(r, prefix + seq.incrementAndGet());
                    t.setDaemon(true);
                    return t;
                },
                new ThreadPoolExecutor.CallerRunsPolicy());
    }
}
