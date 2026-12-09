package com.moonligh.caseanalysis.infra.docparse;

import java.util.concurrent.atomic.AtomicLong;
import java.util.concurrent.atomic.LongAdder;
import org.springframework.stereotype.Component;

/**
 * 材料识别非功能指标（进程内计数）。
 */
@Component
public class RecognitionMetrics {

    private final LongAdder jobsTotal = new LongAdder();
    private final LongAdder jobsSuccess = new LongAdder();
    private final LongAdder jobsPartial = new LongAdder();
    private final LongAdder jobsFailed = new LongAdder();
    private final LongAdder pagesSuccess = new LongAdder();
    private final LongAdder pagesUnreadable = new LongAdder();
    private final LongAdder cacheHits = new LongAdder();
    private final LongAdder ocrElapsedMs = new LongAdder();
    private final AtomicLong lastJobElapsedMs = new AtomicLong();
    private final LongAdder secondReadPages = new LongAdder();
    private final LongAdder conflictCount = new LongAdder();
    private final LongAdder preprocessedPages = new LongAdder();

    public void recordResult(RecognitionResult result){
        if(result==null)return;
        if(result.getPages()!=null)for(RecognizedPage p:result.getPages()){
            if(p.getSecondaryOcrText()!=null&&!p.getSecondaryOcrText().isBlank())secondReadPages.increment();
            if(p.getPreprocessingTransforms()!=null&&!p.getPreprocessingTransforms().isEmpty())preprocessedPages.increment();
        }
        if(result.getConflicts()!=null)conflictCount.add(result.getConflicts().size());
    }

    public void recordJob(
            RecognizeJobStatus status, int pageSuccess, int unreadable, long elapsedMs, boolean cacheHit) {
        jobsTotal.increment();
        if (cacheHit) {
            cacheHits.increment();
        }
        if (status == RecognizeJobStatus.SUCCESS || status == RecognizeJobStatus.TRUNCATED) {
            jobsSuccess.increment();
        } else if (status == RecognizeJobStatus.PARTIAL) {
            jobsPartial.increment();
        } else {
            jobsFailed.increment();
        }
        pagesSuccess.add(Math.max(0, pageSuccess));
        pagesUnreadable.add(Math.max(0, unreadable));
        if (elapsedMs > 0) {
            ocrElapsedMs.add(elapsedMs);
            lastJobElapsedMs.set(elapsedMs);
        }
    }

    public Snapshot snapshot() {
        long total = jobsTotal.sum();
        long pagesOk = pagesSuccess.sum();
        long pagesBad = pagesUnreadable.sum();
        long pageAll = pagesOk + pagesBad;
        return new Snapshot(
                total,
                jobsSuccess.sum(),
                jobsPartial.sum(),
                jobsFailed.sum(),
                pagesOk,
                pagesBad,
                pageAll == 0 ? 0.0 : (double) pagesOk / pageAll,
                cacheHits.sum(),
                total == 0 ? 0.0 : (double) cacheHits.sum() / total,
                ocrElapsedMs.sum(),
                lastJobElapsedMs.get(),secondReadPages.sum(),conflictCount.sum(),preprocessedPages.sum());
    }

    public record Snapshot(
            long jobsTotal,
            long jobsSuccess,
            long jobsPartial,
            long jobsFailed,
            long pagesSuccess,
            long pagesUnreadable,
            double pageSuccessRate,
            long cacheHits,
            double cacheHitRate,
            long ocrElapsedMsTotal,
            long lastJobElapsedMs,long secondReadPages,long conflictCount,long preprocessedPages) {}
}
