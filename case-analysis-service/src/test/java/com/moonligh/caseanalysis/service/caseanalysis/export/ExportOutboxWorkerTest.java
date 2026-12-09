package com.moonligh.caseanalysis.service.caseanalysis.export;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.moonligh.caseanalysis.domain.caseanalysis.model.CaseAnalysisResults;
import com.moonligh.caseanalysis.domain.caseanalysis.model.ExportOutboxRecord;
import com.moonligh.caseanalysis.infra.caseanalysis.CaseAnalysisSessionDocument;
import com.moonligh.caseanalysis.infra.caseanalysis.CaseAnalysisSessionRepository;
import com.moonligh.caseanalysis.infra.export.DocxExportPort;
import com.moonligh.caseanalysis.infra.export.DocxExportResult;
import java.time.LocalDateTime;
import java.util.ArrayList;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class ExportOutboxWorkerTest {

    @Mock
    private CaseAnalysisSessionRepository repository;
    @Mock
    private DocxExportPort exportStorageService;

    @Test
    void processOneMarksSucceededWithDownloadUrl() {
        CaseAnalysisSessionDocument doc = sampleDoc();
        ExportOutboxRecord job = pendingJob();
        when(exportStorageService.exportAndPresign(anyString(), eq("法律意见分析.docx")))
                .thenReturn(new DocxExportResult("key", "法律意见分析.docx", "https://dl", 600L));

        new ExportOutboxWorker(repository, exportStorageService).processOne(doc, job);

        assertEquals("SUCCEEDED", job.getStatus());
        assertEquals("https://dl", job.getDownloadUrl());
        assertEquals(1, job.getAttempts());
        verify(exportStorageService).exportAndPresign(anyString(), eq("法律意见分析.docx"));
    }

    @Test
    void failOrRetryEventuallyMarksFailedAfterMaxAttempts() {
        ExportOutboxRecord job = pendingJob();
        ExportOutboxWorker.failOrRetry(job, "upload failed");
        assertEquals("RETRY_PENDING", job.getStatus());
        assertNotNull(job.getNextRetryAt());

        job.setAttempts(ExportOutboxWorker.MAX_ATTEMPTS);
        ExportOutboxWorker.failOrRetry(job, "upload failed again");
        assertEquals("FAILED", job.getStatus());
        assertEquals("upload failed again", job.getLastError());
    }

    @Test
    void isDueRespectsRetryBackoffWindow() {
        ExportOutboxRecord job = pendingJob();
        assertTrue(ExportOutboxWorker.isDue(job));
        job.setStatus("RETRY_PENDING");
        job.setNextRetryAt(LocalDateTime.now().plusMinutes(5));
        assertFalse(ExportOutboxWorker.isDue(job));
    }

    private static CaseAnalysisSessionDocument sampleDoc() {
        CaseAnalysisSessionDocument doc = new CaseAnalysisSessionDocument();
        doc.setSessionId("s1");
        doc.setTitle("测试");
        CaseAnalysisResults results = new CaseAnalysisResults();
        CaseAnalysisResults.OpinionBlock opinion = new CaseAnalysisResults.OpinionBlock();
        results.setOpinion(opinion);
        doc.setResults(results);
        doc.setExportOutbox(new ArrayList<>());
        return doc;
    }

    private static ExportOutboxRecord pendingJob() {
        ExportOutboxRecord job = new ExportOutboxRecord();
        job.setExportId("exp-1");
        job.setStatus("PENDING");
        job.setAttempts(0);
        job.setFileName("法律意见分析.docx");
        return job;
    }
}
