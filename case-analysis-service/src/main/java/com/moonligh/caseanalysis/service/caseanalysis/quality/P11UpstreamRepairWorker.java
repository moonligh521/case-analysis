package com.moonligh.caseanalysis.service.caseanalysis.quality;

import com.moonligh.caseanalysis.domain.caseanalysis.model.AttachmentSyncPack;
import com.moonligh.caseanalysis.domain.caseanalysis.model.CaseAnalysisRepairJob;
import com.moonligh.caseanalysis.domain.caseanalysis.model.CaseGuardResult;
import com.moonligh.caseanalysis.domain.caseanalysis.req.SyncRunReq;
import com.moonligh.caseanalysis.domain.caseanalysis.enums.CaseAnalysisStatusEnum;
import com.moonligh.caseanalysis.infra.caseanalysis.CaseAnalysisClosureProperties;
import com.moonligh.caseanalysis.infra.caseanalysis.CaseAnalysisSessionDocument;
import com.moonligh.caseanalysis.infra.caseanalysis.CaseAnalysisSessionRepository;
import com.moonligh.caseanalysis.service.attachment.AttachmentService;
import com.moonligh.caseanalysis.service.caseanalysis.CaseAnalysisNodeRunSupport;
import com.moonligh.caseanalysis.service.caseanalysis.CaseAnalysisRepairStageGateway;
import com.moonligh.caseanalysis.service.caseanalysis.MaterialSyncPackResolver;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.context.annotation.Lazy;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

/** 有界的 P11 定向修复；子 run 全部终态后才完成 repair job。 */
@Component
public class P11UpstreamRepairWorker {

    private static final Logger log = LoggerFactory.getLogger(P11UpstreamRepairWorker.class);
    private static final Duration POLL_INTERVAL = Duration.ofSeconds(3);
    private static final Duration MAX_WAIT = Duration.ofMinutes(30);
    private static final Duration STALE = Duration.ofMinutes(20);

    private final CaseAnalysisSessionRepository repository;
    private final AttachmentService attachments;
    private final CaseAnalysisRepairStageGateway repairStages;
    private final CaseAnalysisRepairJobService repairJobService;
    private final CaseAnalysisClosureProperties closureProperties;
    private final MaterialSyncPackResolver materialSyncPackResolver;

    public P11UpstreamRepairWorker(
            CaseAnalysisSessionRepository repository,
            AttachmentService attachments,
            @Lazy CaseAnalysisRepairStageGateway repairStages,
            CaseAnalysisRepairJobService repairJobService,
            CaseAnalysisClosureProperties closureProperties,
            ObjectProvider<MaterialSyncPackResolver> materialSyncPackResolver) {
        this.repository = repository;
        this.attachments = attachments;
        this.repairStages = repairStages;
        this.repairJobService = repairJobService;
        this.closureProperties = closureProperties;
        this.materialSyncPackResolver = materialSyncPackResolver == null
                ? null
                : materialSyncPackResolver.getIfAvailable();
    }

    /** 幂等键：(sessionId, auditRevisionId, defectCode, targetNode, attempt)。 */
    public static String idempotentKey(
            String sessionId,
            String auditRevisionId,
            String defectCode,
            String targetNode,
            int attempt) {
        return String.join(
                "|",
                nullToEmpty(sessionId),
                nullToEmpty(auditRevisionId),
                nullToEmpty(defectCode),
                nullToEmpty(targetNode),
                String.valueOf(Math.max(1, attempt)));
    }

    @Async
    public void repair(String sessionId, String factKey) {
        repair(sessionId, factKey, List.of());
    }

    @Async
    public void repair(String sessionId, String factKey, List<Integer> targetTabs) {
        repair(sessionId, factKey, targetTabs, null, null, null, 1);
    }

    /**
     * 按关键缺陷定向修复；幂等键命中则跳过。修复只使用创建时冻结的 input revision。
     */
    @Async
    public void repair(
            String sessionId,
            String factKey,
            List<Integer> targetTabs,
            String auditRevisionId,
            String defectCode,
            String targetNode,
            int attempt) {
        CaseAnalysisSessionDocument doc = repository.findById(sessionId).orElse(null);
        if (doc == null) {
            return;
        }
        String key = StringUtils.hasText(defectCode)
                ? idempotentKey(sessionId, auditRevisionId, defectCode, targetNode, attempt)
                : factKey;
        if (doc.getUpstreamRepairAttemptedKeys().contains(key)) {
            log.info("skip duplicate repair key={}", key);
            return;
        }
        if (LegacySessionSupport.isLegacyUntraceable(doc)) {
            log.info("skip repair on legacy session sessionId={}", sessionId);
            return;
        }
        CaseAnalysisRepairJob active = repairJobService.findActive(doc);
        if (active != null) {
            log.warn("skip concurrent repair sessionId={} activeJob={}", sessionId, active.getJobId());
            return;
        }
        // 冻结当前输入 revision：后续材料变更不得被本 repair 消费。
        String frozenInputRevision = freezeInputRevision(doc, auditRevisionId);
        doc.getUpstreamRepairAttemptedKeys().add(key);
        CaseAnalysisNodeRunSupport.supersedeActive(doc, "RESULTS");
        String runId = CaseAnalysisNodeRunSupport.start(doc, "RESULTS", "P11_REPAIR", factKey);
        CaseAnalysisNodeRunSupport.mergeMeta(
                doc,
                runId,
                Map.of(
                        "factKey", factKey == null ? "" : factKey,
                        "idempotentKey", key,
                        "auditRevisionId", nullToEmpty(auditRevisionId),
                        "defectCode", nullToEmpty(defectCode),
                        "targetNode", nullToEmpty(targetNode),
                        "frozenInputRevision", frozenInputRevision,
                        "targetTabs", targetTabs == null ? List.of() : targetTabs));
        CaseAnalysisRepairJob job = null;
        if (closureProperties.isRepairJobEnabled()) {
            job = repairJobService.createRunningJob(doc, factKey, doc.getGuard(), runId);
            job.setAuditRevisionId(auditRevisionId);
            job.setDefectCode(defectCode);
            job.setTargetNode(targetNode);
            job.setFrozenInputRevision(frozenInputRevision);
            job.setAttempt(Math.max(1, attempt));
        } else {
            doc.setUpstreamRepairStatus("RUNNING:" + factKey);
        }
        persist(doc);
        boolean finished = false;
        String phase = "PREPARE";
        try {
            // RERUN:P and RERUN:BATCH describe output-only repairs.  They must
            // not rebuild P01–P05: doing so both wastes time and used to enter
            // the repairing lock path for a P08/P09-only defect.
            boolean tabOnly = factKey != null && factKey.startsWith("RERUN:");
            if (!tabOnly) {
                phase = "SYNC_REBUILD";
                markPhase(doc, runId, phase);
                assertFrozenRevision(doc, job, frozenInputRevision);
                runUpstreamRebuild(sessionId, doc);
            }
            phase = "CHILD_RUN";
            markPhase(doc, runId, phase);
            assertFrozenRevision(doc, job, frozenInputRevision);
            List<String> childRunIds = launchChildRuns(sessionId, targetTabs);
            if (job != null) {
                job.setChildRunIds(childRunIds);
            }
            phase = "WAIT_CHILDREN";
            markPhase(doc, runId, phase);
            awaitChildCompletion(sessionId, runId, job == null ? null : job.getJobId());
            doc = repository.findById(sessionId).orElse(doc);
            // repair plan 只能审计其创建时冻结的输入；材料或检索变化必须由最新 guard
            // 新建任务，不能拿旧 targetTabs 继续修补新的成果版本。
            if (job != null && job.getSnapshotId() != null
                    && (doc.getEvidenceSnapshot() == null
                    || !job.getSnapshotId().equals(doc.getEvidenceSnapshot().getSnapshotId()))) {
                throw new IllegalStateException("REPAIR_PLAN_STALE_SNAPSHOT");
            }
            assertFrozenRevision(doc, job, frozenInputRevision);
            phase = "RE_AUDITING";
            markPhase(doc, runId, phase);
            CaseGuardResult reAudited = repairStages.audit(sessionId, currentRepairJobId(sessionId));
            if (!Boolean.TRUE.equals(reAudited.getPassed())) {
                throw new IllegalStateException("repair 后二次质检未通过：" + safeMessage(reAudited));
            }
            phase = "FINALIZE";
            markPhase(doc, runId, phase);
            if (job != null) {
                repairJobService.finish(doc, job.getJobId(), "SUCCEEDED", null, null, childRunIds);
            } else {
                doc.setUpstreamRepairStatus("DONE:" + factKey);
            }
            CaseAnalysisNodeRunSupport.succeed(
                    doc,
                    runId,
                    Map.of(
                            "factKey", factKey == null ? "" : factKey,
                            "idempotentKey", key,
                            "frozenInputRevision", frozenInputRevision,
                            "targetTabs", targetTabs == null ? List.of() : targetTabs));
            persist(doc);
            finished = true;
        } catch (Exception ex) {
            log.warn("P11 repair failed sessionId={} factKey={} phase={}: {}", sessionId, factKey, phase, ex.getMessage());
            doc = repository.findById(sessionId).orElse(doc);
            if (job != null) {
                repairJobService.recordFailureDetail(doc, job.getJobId(), phase, ex);
                repairJobService.finish(
                        doc,
                        job.getJobId(),
                        "MANUAL_REQUIRED",
                        "P11_REPAIR_FAILED",
                        ex.getMessage(),
                        job.getChildRunIds());
            } else {
                doc.setUpstreamRepairStatus("MANUAL_REQUIRED:" + ex.getClass().getSimpleName());
            }
            CaseAnalysisNodeRunSupport.mergeMeta(doc, runId, Map.of(
                    "failurePhase", phase,
                    "exceptionType", ex.getClass().getName()));
            CaseAnalysisNodeRunSupport.fail(doc, runId, "P11_REPAIR_FAILED", safeMessage(ex));
            persist(doc);
            finished = true;
        } finally {
            if (!finished) {
                doc = repository.findById(sessionId).orElse(doc);
                boolean stillRunning = CaseAnalysisNodeRunSupport.activeRuns(doc).stream()
                        .anyMatch(r -> runId.equals(r.getRunId()));
                if (stillRunning) {
                    CaseAnalysisNodeRunSupport.fail(doc, runId, "P11_REPAIR_ABORT", "repair worker 异常退出");
                    if (job != null && StringUtils.hasText(doc.getActiveRepairJobId())) {
                        repairJobService.finish(
                                doc,
                                job.getJobId(),
                                "MANUAL_REQUIRED",
                                "P11_REPAIR_ABORT",
                                "repair worker 异常退出",
                                job.getChildRunIds());
                    }
                    persist(doc);
                }
            }
        }
    }

    static String freezeInputRevision(CaseAnalysisSessionDocument doc, String auditRevisionId) {
        if (StringUtils.hasText(auditRevisionId)) {
            return auditRevisionId;
        }
        if (doc.getEvidenceSnapshot() != null && StringUtils.hasText(doc.getEvidenceSnapshot().getSnapshotId())) {
            return doc.getEvidenceSnapshot().getSnapshotId();
        }
        return CaseAnalysisRepairJobService.guardRevisionId(doc);
    }

    private static void assertFrozenRevision(
            CaseAnalysisSessionDocument doc, CaseAnalysisRepairJob job, String frozenInputRevision) {
        if (!StringUtils.hasText(frozenInputRevision)) {
            return;
        }
        if (job != null && StringUtils.hasText(job.getFrozenInputRevision())
                && !frozenInputRevision.equals(job.getFrozenInputRevision())) {
            throw new IllegalStateException("REPAIR_PLAN_STALE_REVISION");
        }
        if (job != null && job.getSnapshotId() != null
                && doc.getEvidenceSnapshot() != null
                && !job.getSnapshotId().equals(doc.getEvidenceSnapshot().getSnapshotId())) {
            throw new IllegalStateException("REPAIR_PLAN_STALE_REVISION");
        }
    }

    private void persist(CaseAnalysisSessionDocument doc) {
        if (!repository.updateIfVersion(doc, doc.getRowVersion())) {
            log.warn("P11 repair session CAS conflict sessionId={} version={}", doc.getSessionId(), doc.getRowVersion());
            repository.update(doc);
        }
    }

    private void markPhase(CaseAnalysisSessionDocument doc, String runId, String phase) {
        CaseAnalysisNodeRunSupport.mergeMeta(doc, runId, Map.of("repairPhase", phase));
        log.info("P11 repair phase sessionId={} runId={} phase={}", doc.getSessionId(), runId, phase);
        persist(doc);
    }

    private static String safeMessage(Exception ex) {
        return StringUtils.hasText(ex.getMessage()) ? ex.getMessage() : "未提供异常消息";
    }

    private static String safeMessage(CaseGuardResult guard) {
        if (guard == null || guard.getIssues() == null || guard.getIssues().isEmpty()) return "存在未结构化质检问题";
        return String.join("；", guard.getIssues());
    }

    private static String nullToEmpty(String s) {
        return s == null ? "" : s;
    }

    private void runUpstreamRebuild(String sessionId, CaseAnalysisSessionDocument doc) {
        SyncRunReq req = new SyncRunReq();
        req.setSessionId(sessionId);
        req.setSummary(doc.getSync() == null ? null : doc.getSync().getSummary());
        req.setAnalysisFocus(doc.getSync() == null ? null : doc.getSync().getAnalysisFocus());
        req.setCourt(doc.getSync() == null ? null : doc.getSync().getCourt());
        req.setJudge(doc.getSync() == null ? null : doc.getSync().getJudge());
        ArrayList<AttachmentSyncPack> packs = new ArrayList<>();
        for (String id : doc.getAttachmentIds()) {
            AttachmentSyncPack pack = materialSyncPackResolver != null
                    ? materialSyncPackResolver.resolve(id)
                    : attachments.rebuildSyncPack(id);
            if (pack != null) {
                packs.add(pack);
            }
        }
        if (packs.isEmpty()) {
            throw new IllegalStateException("NO_MATERIAL");
        }
        req.setAttachmentPacks(packs);
        String jobId = currentRepairJobId(sessionId);
        repairStages.rebuildThroughP05(req, jobId);
    }

    private List<String> launchChildRuns(String sessionId, List<Integer> targetTabs) {
        if (targetTabs == null || targetTabs.isEmpty()) {
            repairStages.regenerateResults(sessionId, null, currentRepairJobId(sessionId));
        } else {
            for (Integer tab : targetTabs) {
                repairStages.regenerateResults(sessionId, tab, currentRepairJobId(sessionId));
            }
        }
        CaseAnalysisSessionDocument after = repository.findById(sessionId).orElse(null);
        if (after == null) {
            return List.of();
        }
        return CaseAnalysisNodeRunSupport.activeRuns(after).stream()
                .map(r -> r.getRunId())
                .toList();
    }

    private String currentRepairJobId(String sessionId) {
        CaseAnalysisSessionDocument current = repository.findById(sessionId).orElseThrow();
        if (!StringUtils.hasText(current.getActiveRepairJobId())) {
            throw new IllegalStateException("repair job 已失效");
        }
        return current.getActiveRepairJobId();
    }

    private void awaitChildCompletion(String sessionId, String repairRunId, String jobId) throws InterruptedException {
        long deadline = System.currentTimeMillis() + MAX_WAIT.toMillis();
        while (System.currentTimeMillis() < deadline) {
            CaseAnalysisSessionDocument doc = repository.findById(sessionId).orElse(null);
            if (doc == null) {
                return;
            }
            repairJobService.reconcileStaleJobs(doc, STALE);
            CaseAnalysisNodeRunSupport.reconcileStaleRuns(doc, STALE);
            if (jobId != null) {
                repairJobService.touchHeartbeat(doc, jobId);
            }
            if (!repository.updateIfVersion(doc, doc.getRowVersion())) {
                Thread.sleep(POLL_INTERVAL.toMillis());
                continue;
            }
            boolean sessionRunning = CaseAnalysisStatusEnum.RUNNING.getCode().equals(doc.getStatus());
            boolean childrenPending = CaseAnalysisRepairJobService.childRunsPending(doc, repairRunId);
            if (!sessionRunning && !childrenPending) {
                return;
            }
            Thread.sleep(POLL_INTERVAL.toMillis());
        }
        throw new IllegalStateException("repair child runs timeout");
    }
}
