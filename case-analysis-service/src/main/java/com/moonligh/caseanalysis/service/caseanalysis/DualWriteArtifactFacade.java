package com.moonligh.caseanalysis.service.caseanalysis;

import com.moonligh.caseanalysis.analysis.CaseRunScheduler;
import com.moonligh.caseanalysis.analysis.FactSummaryRevision;
import com.moonligh.caseanalysis.analysis.MaterialSummaryService;
import com.moonligh.caseanalysis.analysis.NodeRunCommand;
import com.moonligh.caseanalysis.infra.caseanalysis.CaseAnalysisSessionDocument;
import com.moonligh.caseanalysis.material.OcrArtifactService;
import com.moonligh.caseanalysis.material.OcrRevision;
import java.util.List;

/**
 * P01/P02 工件版本与节点运行表双写。总结重跑只入队 P02，不触发 OCR。
 */
public class DualWriteArtifactFacade {

    private final OcrArtifactService ocr;
    private final MaterialSummaryService summary;
    private final CaseRunScheduler scheduler;
    @org.springframework.beans.factory.annotation.Autowired(required = false)
    private com.moonligh.caseanalysis.analysis.execution.ExecutionTraceScope traceScope;

    public DualWriteArtifactFacade(
            OcrArtifactService ocr, MaterialSummaryService summary, CaseRunScheduler scheduler) {
        this.ocr = ocr;
        this.summary = summary;
        this.scheduler = scheduler;
    }

    public void setTraceScope(com.moonligh.caseanalysis.analysis.execution.ExecutionTraceScope traceScope) {
        this.traceScope = traceScope;
    }

    public String startOcr(CaseAnalysisSessionDocument doc, String attachmentId) {
        String sessionId = sessionId(doc);
        String revision = null;
        if (ocr != null && sessionId != null && attachmentId != null) {
            revision = ocr.submit(sessionId, attachmentId).revision();
        }
        String runId = enqueue(sessionId, "P01", "ATTACHMENT", "att=" + attachmentId, revision);
        return CaseAnalysisNodeRunSupport.start(doc, "OCR", "P01", "att=" + attachmentId, runId);
    }

    public String startSummary(CaseAnalysisSessionDocument doc, List<String> attachmentIds) {
        String sessionId = sessionId(doc);
        String revision = null;
        if (summary != null && sessionId != null) {
            revision = summary.summarize(sessionId, attachmentIds).revision();
        }
        String runId = enqueue(sessionId, "P02", "SESSION", "session", revision);
        return CaseAnalysisNodeRunSupport.start(doc, "SUMMARY", "P02", "session", runId);
    }

    public String rerunOcr(CaseAnalysisSessionDocument doc, String attachmentId) {
        String sessionId = sessionId(doc);
        String revision = null;
        if (ocr != null && sessionId != null && attachmentId != null) {
            ocr.rerun(sessionId, attachmentId);
            OcrRevision latest = ocr.getLatest(sessionId, attachmentId);
            revision = latest.revision();
        }
        if (summary != null && sessionId != null) {
            summary.invalidateAttachment(sessionId, attachmentId);
        }
        String runId = enqueue(sessionId, "P01", "ATTACHMENT", "att=" + attachmentId, revision);
        return CaseAnalysisNodeRunSupport.start(doc, "OCR", "P01", "att=" + attachmentId, runId);
    }

    public String rerunSummary(CaseAnalysisSessionDocument doc, List<String> attachmentIds, String reason) {
        String sessionId = sessionId(doc);
        String revision = null;
        if (summary != null && sessionId != null) {
            FactSummaryRevision created = summary.rerun(sessionId, attachmentIds, reason);
            revision = created.revision();
        }
        String runId = enqueue(sessionId, "P02", "SESSION", "session", revision);
        return CaseAnalysisNodeRunSupport.start(doc, "SUMMARY", "P02", "session", runId);
    }

    private String enqueue(
            String sessionId, String nodeCode, String targetType, String targetRef, String inputRevision) {
        if (scheduler == null || sessionId == null || sessionId.isBlank()) {
            return null;
        }
        return scheduler.enqueue(new NodeRunCommand(
                sessionId, nodeCode, targetType, targetRef, inputRevision, null)
                .withTrace(
                        traceScope == null ? null : traceScope.current().traceId(),
                        traceScope == null ? null : traceScope.current().actionId(),
                        traceScope == null ? null : traceScope.current().tenantId(),
                        traceScope == null ? null : traceScope.current().ownerId()));
    }

    private static String sessionId(CaseAnalysisSessionDocument doc) {
        return doc == null ? null : doc.getSessionId();
    }
}
