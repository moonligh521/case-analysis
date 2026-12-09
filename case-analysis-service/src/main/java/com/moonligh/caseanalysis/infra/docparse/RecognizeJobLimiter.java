package com.moonligh.caseanalysis.infra.docparse;

import com.moonligh.caseanalysis.infra.ocr.OcrProperties;
import jakarta.annotation.PostConstruct;
import java.util.concurrent.Semaphore;
import java.util.concurrent.TimeUnit;
import java.util.function.Supplier;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/**
 * 识别任务入口限流（同仓 DocParse P1）。
 */
@Component
@RequiredArgsConstructor
public class RecognizeJobLimiter {

    private final OcrProperties ocrProperties;
    private volatile Semaphore semaphore;

    @PostConstruct
    void init() {
        semaphore = new Semaphore(Math.max(1, ocrProperties.getMaxConcurrentRecognizeJobs()));
    }

    public <T> T run(Supplier<T> task) {
        Semaphore sem = semaphore;
        if (sem == null) {
            sem = new Semaphore(Math.max(1, ocrProperties.getMaxConcurrentRecognizeJobs()));
            semaphore = sem;
        }
        boolean acquired = false;
        try {
            acquired = sem.tryAcquire(
                    Math.max(1, ocrProperties.getRecognizeQueueWaitSeconds()), TimeUnit.SECONDS);
            if (!acquired) {
                throw new IllegalStateException(
                        "识别队列繁忙，请稍后重试（maxConcurrentRecognizeJobs="
                                + ocrProperties.getMaxConcurrentRecognizeJobs()
                                + "）");
            }
            return task.get();
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("识别排队被中断", e);
        } finally {
            if (acquired) {
                sem.release();
            }
        }
    }
}
