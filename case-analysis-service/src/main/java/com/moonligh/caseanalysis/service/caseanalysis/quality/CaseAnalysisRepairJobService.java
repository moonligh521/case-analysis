package com.moonligh.caseanalysis.service.caseanalysis.quality;

import com.moonligh.caseanalysis.domain.caseanalysis.model.CaseAnalysisRepairJob;
import com.moonligh.caseanalysis.domain.caseanalysis.model.CaseGuardResult;
import com.moonligh.caseanalysis.domain.caseanalysis.model.NodeRunRecord;
import com.moonligh.caseanalysis.infra.caseanalysis.CaseAnalysisSessionDocument;
import com.moonligh.caseanalysis.service.caseanalysis.CaseAnalysisNodeRunSupport;
import java.time.Duration;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

@Component
public class CaseAnalysisRepairJobService {

    public static final String EXEC_IDLE = "IDLE";
    public static final String EXEC_RUNNING = "RUNNING";
    public static final String EXEC_REPAIRING = "REPAIRING";
    public static final String EXEC_TERMINAL = "TERMINAL";

    public CaseAnalysisRepairJob createRunningJob(
            CaseAnalysisSessionDocument doc,
            String factKey,
            CaseGuardResult guard,
            String parentNodeRunId) {
        ensureJobs(doc);
        String guardRevisionId = guardRevisionId(doc);
        int attempt = (int) doc.getRepairJobs().stream()
                .filter(j -> factKey.equals(j.getFactKey()))
                .count() + 1;
        LocalDateTime now = LocalDateTime.now();
        CaseAnalysisRepairJob job = CaseAnalysisRepairJob.builder()
                .jobId(UUID.randomUUID().toString().replace("-", ""))
                .sessionId(doc.getSessionId())
                .guardRevisionId(guardRevisionId)
                .snapshotId(doc.getEvidenceSnapshot() == null ? null : doc.getEvidenceSnapshot().getSnapshotId())
                .inputHash(doc.getEvidenceSnapshot() == null ? null : doc.getEvidenceSnapshot().getHash())
                .issueIds(guard == null || guard.getIssueItems() == null ? List.of() : guard.getIssueItems().stream()
                        .map(item -> item == null ? null : item.getCode()).filter(StringUtils::hasText).distinct().toList())
                .factKey(factKey)
                .targetPlan(guard == null || guard.getRerunPlan() == null
                        ? List.of()
                        : new ArrayList<>(guard.getRerunPlan()))
                .status("RUNNING")
                .attempt(attempt)
                .createdAt(now)
                .startedAt(now)
                .heartbeatAt(now)
                .parentNodeRunId(parentNodeRunId)
                .build();
        doc.getRepairJobs().add(job);
        doc.setActiveRepairJobId(job.getJobId());
        doc.setExecutionStatus(EXEC_REPAIRING);
        doc.setUpstreamRepairStatus("RUNNING:" + factKey);
        return job;
    }

    public CaseAnalysisRepairJob findActive(CaseAnalysisSessionDocument doc) {
        if (doc == null || !StringUtils.hasText(doc.getActiveRepairJobId())) {
            return null;
        }
        ensureJobs(doc);
        for (CaseAnalysisRepairJob job : doc.getRepairJobs()) {
            if (doc.getActiveRepairJobId().equals(job.getJobId()) && isActive(job)) {
                return job;
            }
        }
        return null;
    }

    public void touchHeartbeat(CaseAnalysisSessionDocument doc, String jobId) {
        CaseAnalysisRepairJob job = findJob(doc, jobId);
        if (job != null) {
            job.setHeartbeatAt(LocalDateTime.now());
        }
    }

    public void finish(
            CaseAnalysisSessionDocument doc,
            String jobId,
            String status,
            String errorCode,
            String errorMessage,
            List<String> childRunIds) {
        CaseAnalysisRepairJob job = findJob(doc, jobId);
        if (job == null) {
            return;
        }
        job.setStatus(status);
        job.setFinishedAt(LocalDateTime.now());
        job.setErrorCode(errorCode);
        job.setErrorMessage(errorMessage);
        if (childRunIds != null) {
            job.setChildRunIds(new ArrayList<>(childRunIds));
        }
        doc.setActiveRepairJobId(null);
        doc.setExecutionStatus(EXEC_TERMINAL);
        doc.setUpstreamRepairStatus(
                "SUCCEEDED".equals(status) ? "DONE:" + job.getFactKey()
                        : "MANUAL_REQUIRED:" + (errorCode == null ? status : errorCode));
    }

    public void recordFailureDetail(CaseAnalysisSessionDocument doc, String jobId, String phase, Exception error) {
        CaseAnalysisRepairJob job = findJob(doc, jobId);
        if (job == null) {
            return;
        }
        job.setFailurePhase(phase);
        String message = error == null || !StringUtils.hasText(error.getMessage())
                ? "未提供异常消息" : error.getMessage();
        job.setFailureTrace((error == null ? "unknown" : error.getClass().getName()) + ": " + message);
    }

    public int reconcileStaleJobs(CaseAnalysisSessionDocument doc, Duration maxAge) {
        if (doc == null || maxAge == null) {
            return 0;
        }
        ensureJobs(doc);
        LocalDateTime cutoff = LocalDateTime.now().minus(maxAge);
        int count = 0;
        for (CaseAnalysisRepairJob job : doc.getRepairJobs()) {
            if (!isActive(job)) {
                continue;
            }
            LocalDateTime hb = job.getHeartbeatAt() == null ? job.getStartedAt() : job.getHeartbeatAt();
            if (hb != null && hb.isBefore(cutoff)) {
                job.setStatus("MANUAL_REQUIRED");
                job.setErrorCode("STALE_REPAIR");
                job.setErrorMessage("repair heartbeat 超时");
                job.setFinishedAt(LocalDateTime.now());
                count++;
                if (job.getJobId().equals(doc.getActiveRepairJobId())) {
                    doc.setActiveRepairJobId(null);
                    doc.setExecutionStatus(EXEC_TERMINAL);
                    doc.setUpstreamRepairStatus("MANUAL_REQUIRED:STALE_REPAIR");
                    CaseAnalysisNodeRunSupport.fail(
                            doc, job.getParentNodeRunId(), "STALE_REPAIR", "repair heartbeat 超时");
                }
            }
        }
        return count;
    }

    public static boolean childRunsPending(CaseAnalysisSessionDocument doc, String repairRunId) {
        for (NodeRunRecord run : CaseAnalysisNodeRunSupport.activeRuns(doc)) {
            if (repairRunId != null && repairRunId.equals(run.getRunId())) {
                continue;
            }
            if ("P11_REPAIR".equals(run.getPromptNode())) {
                continue;
            }
            return true;
        }
        return false;
    }

    public static String guardRevisionId(CaseAnalysisSessionDocument doc) {
        String run = doc.getRetrievalRunId() == null ? "none" : doc.getRetrievalRunId();
        int ver = doc.getResultVersion() == null ? 0 : doc.getResultVersion();
        return run + ":v" + ver;
    }

    public static String businessStatus(CaseAnalysisSessionDocument doc) {
        if (doc.getGuard() != null && "BLOCKED".equals(doc.getGuard().getStatus())) {
            return "BLOCKED";
        }
        if (doc.getGuard() != null && Boolean.FALSE.equals(doc.getGuard().getPassed())
                && !"BLOCKED".equals(doc.getGuard().getStatus())) {
            return "FAILED";
        }
        if (doc.getGuard() != null && "PASSED_WITH_WARNINGS".equals(doc.getGuard().getStatus())) {
            return "DONE";
        }
        if (doc.getGuard() != null && Boolean.TRUE.equals(doc.getGuard().getPassed())) {
            return "DONE";
        }
        return doc.getStep() == null || doc.getStep() < 4 ? "ANALYZING" : "DONE";
    }

    private static boolean isActive(CaseAnalysisRepairJob job) {
        return job != null && ("QUEUED".equals(job.getStatus()) || "RUNNING".equals(job.getStatus()));
    }

    private static CaseAnalysisRepairJob findJob(CaseAnalysisSessionDocument doc, String jobId) {
        ensureJobs(doc);
        for (CaseAnalysisRepairJob job : doc.getRepairJobs()) {
            if (jobId.equals(job.getJobId())) {
                return job;
            }
        }
        return null;
    }

    private static void ensureJobs(CaseAnalysisSessionDocument doc) {
        if (doc.getRepairJobs() == null) {
            doc.setRepairJobs(new ArrayList<>());
        }
    }
}
