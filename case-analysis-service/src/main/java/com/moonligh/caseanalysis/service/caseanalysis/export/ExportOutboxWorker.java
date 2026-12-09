package com.moonligh.caseanalysis.service.caseanalysis.export;

import com.moonligh.caseanalysis.domain.caseanalysis.model.ExportOutboxRecord;
import com.moonligh.caseanalysis.infra.caseanalysis.CaseAnalysisSessionDocument;
import com.moonligh.caseanalysis.infra.caseanalysis.CaseAnalysisSessionRepository;
import com.moonligh.caseanalysis.infra.export.DocxExportPort;
import com.moonligh.caseanalysis.infra.export.DocxExportResult;
import com.moonligh.caseanalysis.service.caseanalysis.CaseAnalysisOrchestratorImpl;
import com.moonligh.caseanalysis.service.caseanalysis.CaseAnalysisReportRenderer;
import java.time.LocalDateTime;
import java.util.List;
import lombok.RequiredArgsConstructor;
import lombok.extern.log4j.Log4j2;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * 导出 Outbox 消费者：PENDING/RETRY_PENDING → PROCESSING → SUCCEEDED/FAILED。
 * 导出失败不影响分析会话发布状态。
 */
@Log4j2
@Component
@RequiredArgsConstructor
public class ExportOutboxWorker {

    public static final int MAX_ATTEMPTS = 3;

    private final CaseAnalysisSessionRepository repository;
    private final DocxExportPort exportStorageService;

    @Scheduled(fixedDelayString = "${legal-ai.case-analysis.export-outbox-delay-ms:5000}")
    public int processDueJobs() {
        int processed = 0;
        List<CaseAnalysisSessionDocument> sessions;
        try {
            sessions = repository.list(50);
        } catch (Exception e) {
            log.debug("导出 Outbox 扫描跳过: {}", e.getMessage());
            return 0;
        }
        for (CaseAnalysisSessionDocument doc : sessions) {
            if (doc == null || doc.getExportOutbox() == null) continue;
            boolean dirty = false;
            for (ExportOutboxRecord job : doc.getExportOutbox()) {
                if (job == null || !isDue(job)) continue;
                dirty = true;
                processOne(doc, job);
                processed++;
            }
            if (dirty) {
                try {
                    repository.update(doc);
                } catch (Exception e) {
                    log.warn("导出 Outbox 持久化失败 sessionId={}: {}", doc.getSessionId(), e.getMessage());
                }
            }
        }
        return processed;
    }

    /** 测试/同步强制消费入口。 */
    public void processOne(CaseAnalysisSessionDocument doc, ExportOutboxRecord job) {
        job.setStatus("PROCESSING");
        job.setAttempts(job.getAttempts() + 1);
        job.setUpdatedAt(LocalDateTime.now());
        try {
            if (doc.getResults() == null) {
                throw new IllegalStateException("缺少分析成果，无法导出");
            }
            String content = CaseAnalysisReportRenderer.render(
                    doc.getTitle(), doc.getOrganize(), doc.getDisputes(), doc.getResults());
            DocxExportResult result = exportStorageService.exportAndPresign(
                    content, job.getFileName() == null ? CaseAnalysisOrchestratorImpl.EXPORT_FILE_NAME : job.getFileName());
            job.setStatus("SUCCEEDED");
            job.setStorageKey(result.storageKey());
            job.setDownloadUrl(result.downloadUrl());
            job.setExpireSeconds(result.expireSeconds());
            job.setLastError(null);
            job.setNextRetryAt(null);
            job.setUpdatedAt(LocalDateTime.now());
        } catch (RuntimeException e) {
            failOrRetry(job, e.getMessage());
        }
    }

    static void failOrRetry(ExportOutboxRecord job, String message) {
        job.setLastError(message);
        job.setUpdatedAt(LocalDateTime.now());
        if (job.getAttempts() >= MAX_ATTEMPTS) {
            job.setStatus("FAILED");
            job.setNextRetryAt(null);
            return;
        }
        job.setStatus("RETRY_PENDING");
        long backoffSec = Math.min(300, 5L << Math.min(job.getAttempts(), 6));
        job.setNextRetryAt(LocalDateTime.now().plusSeconds(backoffSec));
    }

    static boolean isDue(ExportOutboxRecord job) {
        String status = job.getStatus();
        if (!"PENDING".equals(status) && !"RETRY_PENDING".equals(status)) return false;
        if (job.getNextRetryAt() != null && LocalDateTime.now().isBefore(job.getNextRetryAt())) return false;
        return true;
    }
}
