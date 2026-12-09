package com.moonligh.caseanalysis.service.caseanalysis;

import com.moonligh.caseanalysis.analysis.execution.ExecutionSpanCatalog;
import com.moonligh.caseanalysis.analysis.execution.ExecutionTraceScope;
import com.moonligh.caseanalysis.common.core.exception.LegalAiException;
import com.moonligh.caseanalysis.domain.caseanalysis.enums.CaseAnalysisErrorCode;
import com.moonligh.caseanalysis.domain.caseanalysis.enums.CaseAnalysisNextStepAction;
import com.moonligh.caseanalysis.domain.caseanalysis.enums.CaseAnalysisStatusEnum;
import com.moonligh.caseanalysis.domain.caseanalysis.model.CaseAnalysisActionRecord;
import com.moonligh.caseanalysis.domain.caseanalysis.model.StandaloneInputPack;
import com.moonligh.caseanalysis.domain.caseanalysis.req.NextStepReq;
import com.moonligh.caseanalysis.domain.caseanalysis.res.NextStepRes;
import com.moonligh.caseanalysis.infra.caseanalysis.CaseAnalysisSessionDocument;
import com.moonligh.caseanalysis.infra.caseanalysis.CaseAnalysisSessionRepository;
import com.moonligh.caseanalysis.material.CaseMaterialFactSet;
import com.moonligh.caseanalysis.material.MaterialAttachmentRef;
import com.moonligh.caseanalysis.material.MaterialFactQuery;
import com.moonligh.caseanalysis.service.attachment.AttachmentService;
import com.moonligh.caseanalysis.service.caseanalysis.quality.CaseAnalysisRepairJobService;
import com.moonligh.caseanalysis.service.caseanalysis.quality.QualityEnforcementProperties;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import lombok.extern.slf4j.Slf4j;
import org.springframework.util.StringUtils;

@Slf4j
public class CaseAnalysisNextStepService {

    static final long CLAIM_TIMEOUT_MS = java.time.Duration.ofMinutes(20).toMillis();

    private final CaseAnalysisSessionRepository repository;
    private final CaseAnalysisSessionRevisionService revisionService;
    private final CaseAnalysisActionIdempotencyStore idempotencyStore;
    private final CaseAnalysisNextStepActionExecutor executor;
    private final CaseAnalysisSessionStateReconciler stateReconciler;
    private final QualityEnforcementProperties qualityEnforcement;
    private final StandaloneInputPackAssembler inputPackAssembler;
    private final P02ReadinessGate p02ReadinessGate;
    private final MaterialFactQuery materialFactQuery;
    private final AttachmentService attachmentService;
    private ExecutionTraceScope executionTraceScope;

    public CaseAnalysisNextStepService(
            CaseAnalysisSessionRepository repository,
            CaseAnalysisSessionRevisionService revisionService,
            CaseAnalysisActionIdempotencyStore idempotencyStore,
            CaseAnalysisNextStepActionExecutor executor) {
        this(repository, revisionService, idempotencyStore, executor, ignored -> {}, null, null, null, null, null);
    }

    public CaseAnalysisNextStepService(
            CaseAnalysisSessionRepository repository,
            CaseAnalysisSessionRevisionService revisionService,
            CaseAnalysisActionIdempotencyStore idempotencyStore,
            CaseAnalysisNextStepActionExecutor executor,
            CaseAnalysisSessionStateReconciler stateReconciler) {
        this(repository, revisionService, idempotencyStore, executor, stateReconciler, null, null, null, null, null);
    }

    public CaseAnalysisNextStepService(
            CaseAnalysisSessionRepository repository,
            CaseAnalysisSessionRevisionService revisionService,
            CaseAnalysisActionIdempotencyStore idempotencyStore,
            CaseAnalysisNextStepActionExecutor executor,
            CaseAnalysisSessionStateReconciler stateReconciler,
            QualityEnforcementProperties qualityEnforcement) {
        this(repository, revisionService, idempotencyStore, executor, stateReconciler,
                qualityEnforcement, null, null, null, null);
    }

    public CaseAnalysisNextStepService(
            CaseAnalysisSessionRepository repository,
            CaseAnalysisSessionRevisionService revisionService,
            CaseAnalysisActionIdempotencyStore idempotencyStore,
            CaseAnalysisNextStepActionExecutor executor,
            CaseAnalysisSessionStateReconciler stateReconciler,
            QualityEnforcementProperties qualityEnforcement,
            StandaloneInputPackAssembler inputPackAssembler,
            P02ReadinessGate p02ReadinessGate) {
        this(repository, revisionService, idempotencyStore, executor, stateReconciler,
                qualityEnforcement, inputPackAssembler, p02ReadinessGate, null, null);
    }

    public CaseAnalysisNextStepService(
            CaseAnalysisSessionRepository repository,
            CaseAnalysisSessionRevisionService revisionService,
            CaseAnalysisActionIdempotencyStore idempotencyStore,
            CaseAnalysisNextStepActionExecutor executor,
            CaseAnalysisSessionStateReconciler stateReconciler,
            QualityEnforcementProperties qualityEnforcement,
            StandaloneInputPackAssembler inputPackAssembler,
            P02ReadinessGate p02ReadinessGate,
            MaterialFactQuery materialFactQuery,
            AttachmentService attachmentService) {
        this.repository = repository;
        this.revisionService = revisionService;
        this.idempotencyStore = idempotencyStore;
        this.executor = executor;
        this.stateReconciler = stateReconciler;
        this.qualityEnforcement =
                qualityEnforcement == null ? new QualityEnforcementProperties() : qualityEnforcement;
        this.inputPackAssembler = inputPackAssembler;
        this.p02ReadinessGate = p02ReadinessGate;
        this.materialFactQuery = materialFactQuery;
        this.attachmentService = attachmentService;
    }

    public void setExecutionTraceScope(ExecutionTraceScope executionTraceScope) {
        this.executionTraceScope = executionTraceScope;
    }

    public NextStepRes nextStep(NextStepReq req) {
        validateRequest(req);
        CaseAnalysisSessionDocument doc = repository.findById(req.getSessionId())
                .orElseThrow(() -> new IllegalArgumentException(
                        "会话不存在：sessionId=" + req.getSessionId()));
        var replay = idempotencyStore.find(req.getSessionId(), req.getActionId());
        if (replay.isPresent()) {
            if (!replay.get().matches(req.getExpectedRevision(), req.getAction())) {
                throw error(
                        CaseAnalysisErrorCode.IDEMPOTENCY_CONFLICT,
                        "actionId 已绑定到不同 revision/action payload");
            }
            if ("RUNNING".equals(replay.get().status())) {
                stateReconciler.reconcile(doc);
                reconcileStaleClaim(doc);
                replay = idempotencyStore.find(req.getSessionId(), req.getActionId());
            }
            return copy(replay.get().response(), true);
        }
        stateReconciler.reconcile(doc);
        reconcileStaleClaim(doc);

        long currentRevision = revisionService.current(doc, req.getAction());
        if (currentRevision != req.getExpectedRevision()) {
            throw error(
                    CaseAnalysisErrorCode.REVISION_CONFLICT,
                    "expectedRevision=" + req.getExpectedRevision() + ", currentRevision=" + currentRevision);
        }

        rejectCompetingClaim(doc, req, currentRevision);
        requireAvailable(doc, req.getAction());
        freezeStandaloneInputPack(doc, req.getAction());

        String runId = UUID.randomUUID().toString();
        NextStepRes runningResponse = response(req, currentRevision, runId, "RUNNING");

        Instant now = Instant.now();
        CaseAnalysisActionRecord running = CaseAnalysisActionRecord.running(
                req.getSessionId(), currentRevision, req.getActionId(), req.getAction(), runningResponse, now);
        if (!idempotencyStore.claim(running)) {
            return idempotencyStore.find(req.getSessionId(), req.getActionId())
                    .map(record -> {
                        if (!record.matches(req.getExpectedRevision(), req.getAction())) {
                            throw error(
                                    CaseAnalysisErrorCode.IDEMPOTENCY_CONFLICT,
                                    "actionId 已绑定到不同 revision/action payload");
                        }
                        return copy(record.response(), true);
                    })
                    .orElseThrow(() -> error(CaseAnalysisErrorCode.RUNNING, "动作已被并发请求占用"));
        }
        try {
            claimRevision(doc, req, currentRevision, runId);
            if (executionTraceScope != null) {
                executionTraceScope.openTrace(req.getSessionId(), req.getActionId(), req.getAction().name());
                executionTraceScope.inSpan(ExecutionSpanCatalog.ACTION_CLAIM, () -> {});
            }
        } catch (LegalAiException conflict) {
            NextStepRes failed = copy(runningResponse, false);
            failed.setStatus("CONFLICT");
            failed.setErrorCode(conflict.getErrorCode());
            failed.setErrorMessage(conflict.getMessage());
            idempotencyStore.update(running.complete(
                    "CONFLICT", failed, conflict.getErrorCode(), conflict.getMessage(), Instant.now()));
            throw conflict;
        }

        try {
            CaseAnalysisNextStepExecution execution =
                    executor.execute(req.getSessionId(), req.getAction(), req.getActionId(), runId);
            String downstreamStatus = execution == null || execution.status() == null
                    ? defaultDownstreamStatus(req.getAction())
                    : execution.status();
            NextStepRes completedResponse = response(req, currentRevision, runId, downstreamStatus);
            if (!"RUNNING".equals(downstreamStatus)) {
                if (!completeSessionClaim(req, currentRevision, "SUCCEEDED", true)) {
                    throw error(
                            CaseAnalysisErrorCode.REVISION_CONFLICT,
                            "nextStep 完成状态 CAS 重试耗尽");
                }
                idempotencyStore.update(running.complete(
                        "SUCCEEDED", completedResponse, null, null, Instant.now()));
            }
            return completedResponse;
        } catch (LegalAiException e) {
            recordFailure(running, req, currentRevision, runId, e);
            throw e;
        } catch (Exception e) {
            LegalAiException gate = normalizeGate(e, req.getAction());
            if (gate != null) {
                recordFailure(running, req, currentRevision, runId, gate);
                throw gate;
            }
            recordInfrastructureFailure(running, req, currentRevision, runId, e);
            if (e instanceof RuntimeException runtime) {
                throw runtime;
            }
            throw new IllegalStateException(e.getMessage(), e);
        } finally {
            if (executionTraceScope != null) {
                executionTraceScope.close();
            }
        }
    }

    public void completeAsyncAction(
            String sessionId,
            String actionId,
            boolean succeeded,
            String errorCode,
            String errorMessage) {
        if (sessionId == null || actionId == null) {
            return;
        }
        CaseAnalysisSessionDocument doc = repository.findById(sessionId).orElse(null);
        if (doc == null
                || doc.getNextStepActionRevision() == null
                || !actionId.equals(doc.getNextStepActionId())) {
            return;
        }
        long revision = doc.getNextStepActionRevision();
        String status = succeeded ? "SUCCEEDED" : "FAILED";
        boolean persisted = false;
        for (int attempt = 0; attempt < 3; attempt++) {
            int rowVersion = doc.getRowVersion() == null ? 0 : doc.getRowVersion();
            doc.setNextStepActionStatus(status);
            if (!succeeded && errorMessage != null) {
                doc.setErrorMessage(errorMessage);
            }
            if (repository.updateIfVersion(doc, rowVersion)) {
                persisted = true;
                break;
            }
            doc = repository.findById(sessionId).orElse(null);
            if (doc == null || !actionId.equals(doc.getNextStepActionId())) {
                return;
            }
        }
        if (!persisted) {
            log.warn(
                    "async nextStep completion lost CAS retries sessionId={} actionId={} status={}",
                    sessionId, actionId, status);
            return;
        }
        idempotencyStore.find(sessionId, revision, actionId).ifPresent(record -> {
            NextStepRes completed = copy(record.response(), false);
            completed.setStatus(status);
            completed.setErrorCode(errorCode);
            completed.setErrorMessage(errorMessage);
            idempotencyStore.update(record.complete(
                    status, completed, errorCode, errorMessage, Instant.now()));
        });
    }

    private void claimRevision(
            CaseAnalysisSessionDocument doc, NextStepReq req, long currentRevision, String runId) {
        int rowVersion = doc.getRowVersion() == null ? 0 : doc.getRowVersion();
        doc.setNextStepActionId(req.getActionId());
        doc.setNextStepActionRevision(currentRevision);
        doc.setNextStepAction(req.getAction());
        doc.setNextStepActionStatus("RUNNING");
        doc.setNextStepRunId(runId);
        doc.setNextStepClaimedAtMs(System.currentTimeMillis());
        doc.setStatus(CaseAnalysisStatusEnum.RUNNING.getCode());
        if (!repository.updateIfVersion(doc, rowVersion)) {
            throw error(CaseAnalysisErrorCode.REVISION_CONFLICT, "会话 revision claim 已被其他动作占用");
        }
    }

    private void recordFailure(
            CaseAnalysisActionRecord running,
            NextStepReq req,
            long revision,
            String runId,
            LegalAiException exception) {
        NextStepRes failed = response(req, revision, runId, "FAILED");
        failed.setErrorCode(exception.getErrorCode());
        failed.setErrorMessage(exception.getMessage());
        if (completeSessionClaim(req, revision, "FAILED", true)) {
            idempotencyStore.update(running.complete(
                    "FAILED", failed, exception.getErrorCode(), exception.getMessage(), Instant.now()));
        }
    }

    private void recordInfrastructureFailure(
            CaseAnalysisActionRecord running,
            NextStepReq req,
            long revision,
            String runId,
            Exception exception) {
        NextStepRes failed = response(req, revision, runId, "FAILED");
        failed.setErrorMessage(exception.getMessage());
        if (completeSessionClaim(req, revision, "FAILED", true)) {
            idempotencyStore.update(running.complete(
                    "FAILED", failed, null, exception.getMessage(), Instant.now()));
        }
    }

    private boolean completeSessionClaim(
            NextStepReq req, long revision, String status, boolean restoreReady) {
        for (int attempt = 0; attempt < 3; attempt++) {
            CaseAnalysisSessionDocument current = repository.findById(req.getSessionId()).orElse(null);
            if (current == null
                    || current.getNextStepAction() != req.getAction()
                    || current.getNextStepActionRevision() == null
                    || current.getNextStepActionRevision() != revision
                    || !req.getActionId().equals(current.getNextStepActionId())) {
                return false;
            }
            int rowVersion = current.getRowVersion() == null ? 0 : current.getRowVersion();
            current.setNextStepActionStatus(status);
            if (restoreReady && CaseAnalysisStatusEnum.RUNNING.getCode().equals(current.getStatus())) {
                current.setStatus(CaseAnalysisStatusEnum.READY.getCode());
            }
            if (repository.updateIfVersion(current, rowVersion)) {
                return true;
            }
        }
        log.warn(
                "nextStep claim completion lost optimistic-lock retries sessionId={} action={} revision={} actionId={} status={}",
                req.getSessionId(),
                req.getAction(),
                revision,
                req.getActionId(),
                status);
        return false;
    }

    private void reconcileStaleClaim(CaseAnalysisSessionDocument doc) {
        if (!"RUNNING".equals(doc.getNextStepActionStatus())
                || doc.getNextStepClaimedAtMs() == null
                || System.currentTimeMillis() - doc.getNextStepClaimedAtMs() <= CLAIM_TIMEOUT_MS) {
            return;
        }
        int rowVersion = doc.getRowVersion() == null ? 0 : doc.getRowVersion();
        doc.setNextStepActionStatus("FAILED");
        if (!hasActiveWork(doc)
                && CaseAnalysisStatusEnum.RUNNING.getCode().equals(doc.getStatus())) {
            doc.setStatus(CaseAnalysisStatusEnum.READY.getCode());
        }
        if (!repository.updateIfVersion(doc, rowVersion)) {
            throw error(CaseAnalysisErrorCode.REVISION_CONFLICT, "stale action claim 回收时发生并发冲突");
        }
        if (doc.getNextStepAction() == null
                || doc.getNextStepActionRevision() == null
                || doc.getNextStepActionId() == null) {
            return;
        }
        idempotencyStore
                .find(doc.getSessionId(), doc.getNextStepActionRevision(), doc.getNextStepActionId())
                .ifPresent(record -> {
                    NextStepRes failed = copy(record.response(), false);
                    failed.setStatus("FAILED");
                    failed.setErrorCode(CaseAnalysisErrorCode.STALE_RESULT.name());
                    failed.setErrorMessage("nextStep action claim 已超时回收");
                    idempotencyStore.update(record.complete(
                            "FAILED",
                            failed,
                            CaseAnalysisErrorCode.STALE_RESULT.name(),
                            failed.getErrorMessage(),
                            Instant.now()));
                });
    }

    private static boolean hasActiveWork(CaseAnalysisSessionDocument doc) {
        if (!CaseAnalysisNodeRunSupport.activeRuns(doc).isEmpty()
                || CaseAnalysisRepairJobService.EXEC_RUNNING.equals(doc.getExecutionStatus())
                || CaseAnalysisRepairJobService.EXEC_REPAIRING.equals(doc.getExecutionStatus())) {
            return true;
        }
        if (doc.getActiveRepairJobId() == null || doc.getRepairJobs() == null) {
            return false;
        }
        return doc.getRepairJobs().stream()
                .anyMatch(job -> job != null
                        && doc.getActiveRepairJobId().equals(job.getJobId())
                        && ("QUEUED".equals(job.getStatus()) || "RUNNING".equals(job.getStatus())));
    }

    private static void rejectCompetingClaim(
            CaseAnalysisSessionDocument doc, NextStepReq req, long currentRevision) {
        if (req.getAction() != doc.getNextStepAction()
                || doc.getNextStepActionRevision() == null
                || doc.getNextStepActionRevision() != currentRevision
                || req.getActionId().equals(doc.getNextStepActionId())) {
            return;
        }
        if ("RUNNING".equals(doc.getNextStepActionStatus())) {
            throw error(CaseAnalysisErrorCode.RUNNING, "当前 revision 已由其他 actionId claim");
        }
    }

    private static void validateRequest(NextStepReq req) {
        if (req == null || req.getAction() == null) {
            throw error(CaseAnalysisErrorCode.STEP_NOT_ALLOWED, "nextStep action 不能为空");
        }
        if (req.getSessionId() == null || req.getSessionId().isBlank()) {
            throw new IllegalArgumentException("会话不能为空");
        }
        if (req.getExpectedRevision() == null) {
            throw new IllegalArgumentException("expectedRevision 不能为空");
        }
        if (req.getActionId() == null || req.getActionId().isBlank()) {
            throw new IllegalArgumentException("actionId 不能为空");
        }
    }

    private void requireAvailable(
            CaseAnalysisSessionDocument doc, CaseAnalysisNextStepAction action) {
        if (CaseAnalysisStatusEnum.RUNNING.getCode().equals(doc.getStatus())
                || CaseAnalysisRepairJobService.EXEC_RUNNING.equals(doc.getExecutionStatus())
                || CaseAnalysisRepairJobService.EXEC_REPAIRING.equals(doc.getExecutionStatus())) {
            throw error(CaseAnalysisErrorCode.RUNNING, "当前会话正在分析中");
        }
        switch (action) {
            case STEP1_NEXT -> {
                if (doc.getSync() == null) {
                    throw error(CaseAnalysisErrorCode.P02_NOT_READY, "P02 尚未形成可用同步快照");
                }
            }
            case STEP2_NEXT -> {
                if (!CaseAnalysisPrerequisitePolicy.p03Ready(doc, qualityEnforcement)) {
                    throw error(CaseAnalysisErrorCode.P03_NOT_READY, "P03 不是当前可用结果");
                }
                requireCurrentCanonicalLedger(doc);
            }
            case STEP3_NEXT -> {
                if (!CaseAnalysisPrerequisitePolicy.p05Ready(doc, qualityEnforcement)) {
                    throw error(CaseAnalysisErrorCode.P05_NOT_READY, "P05 不是当前可用结果");
                }
                var readiness =
                        com.moonligh.caseanalysis.service.caseanalysis.projection.IssueConclusionProjectionContext
                                .preflightReadiness(doc);
                if (readiness
                        == com.moonligh.caseanalysis.service.caseanalysis.projection.IssueConclusionProjectionContext
                                .Readiness.P05_NOT_READY) {
                    throw error(CaseAnalysisErrorCode.P05_NOT_READY,
                            com.moonligh.caseanalysis.service.caseanalysis.projection.IssueConclusionProjectionContext
                                    .preflightReadinessMessage(doc));
                }
                if (readiness
                        == com.moonligh.caseanalysis.service.caseanalysis.projection.IssueConclusionProjectionContext
                                .Readiness.STALE_RESULT) {
                    throw error(CaseAnalysisErrorCode.STALE_RESULT,
                            com.moonligh.caseanalysis.service.caseanalysis.projection.IssueConclusionProjectionContext
                                    .preflightReadinessMessage(doc));
                }
            }
        }
    }

    private static void requireCurrentCanonicalLedger(CaseAnalysisSessionDocument doc) {
        var organize = doc.getOrganize();
        String current = String.valueOf(doc.getFactRevision() == null ? 0L : doc.getFactRevision());
        if (organize == null
                || "UNRESOLVED".equals(organize.getScenarioType())
                || organize.getPropositions() == null
                || organize.getPropositions().isEmpty()
                || organize.getElements() == null
                || organize.getElements().isEmpty()
                || !current.equals(organize.getLedgerFactRevision())
                || organize.getPropositions().stream().anyMatch(
                        row -> row == null || !current.equals(row.getRevision()))
                || organize.getElements().stream().anyMatch(
                        row -> row == null || !current.equals(row.getRevision()))) {
            throw error(
                    CaseAnalysisErrorCode.P03_NOT_READY,
                    "P03_NOT_READY: canonical ledger missing or stale for factRevision=" + current);
        }
    }

    private void freezeStandaloneInputPack(
            CaseAnalysisSessionDocument doc, CaseAnalysisNextStepAction action) {
        if (action != CaseAnalysisNextStepAction.STEP1_NEXT || inputPackAssembler == null) {
            if (action == CaseAnalysisNextStepAction.STEP1_NEXT) {
                throw new IllegalStateException("StandaloneInputPackAssembler/P02ReadinessGate 未配置");
            }
            return;
        }
        if (p02ReadinessGate == null) {
            throw new IllegalStateException("StandaloneInputPackAssembler/P02ReadinessGate 未配置");
        }
        // draft/save 已取代 sync/run：ConfirmedAttachmentGate 不再触发，须在冻结前重建会话事实集。
        rebuildCaseMaterialFactSet(doc);
        StandaloneInputPack pack = inputPackAssembler.assemble(doc);
        p02ReadinessGate.validate(pack);
        doc.setStandaloneInputPack(pack);
        var priorSync = doc.getSync();
        var frozenSync = inputPackAssembler.project(pack);
        if (priorSync != null) {
            frozenSync.setCaseFactSetId(priorSync.getCaseFactSetId());
        }
        doc.setSync(frozenSync);
    }

    private void rebuildCaseMaterialFactSet(CaseAnalysisSessionDocument doc) {
        if (doc == null || materialFactQuery == null || attachmentService == null) {
            return;
        }
        List<MaterialAttachmentRef> refs = new ArrayList<>();
        List<String> ids = doc.getAttachmentIds() == null ? List.of() : doc.getAttachmentIds();
        for (String raw : ids) {
            if (!StringUtils.hasText(raw)) {
                continue;
            }
            String attachmentId = raw.trim();
            var attachment = attachmentService.find(attachmentId).orElse(null);
            if (attachment == null) {
                continue;
            }
            String status = attachment.getOrganizeStatus();
            if (!"OK".equals(status) && !"PARTIAL".equals(status)) {
                throw error(
                        CaseAnalysisErrorCode.P02_NOT_READY,
                        "附件页段事实尚未就绪：" + attachment.getFileName()
                                + "；organizeStatus=" + (status == null ? "未知" : status));
            }
            if (!StringUtils.hasText(attachment.getOrganizeVersion())) {
                throw error(
                        CaseAnalysisErrorCode.P02_NOT_READY,
                        "附件缺少材料版本，无法重建案情事实集：" + attachment.getFileName());
            }
            refs.add(new MaterialAttachmentRef(
                    attachmentId, attachment.getOrganizeVersion(), attachment.getFileName()));
        }
        if (refs.isEmpty()) {
            return;
        }
        String focus = doc.getSync() == null ? null : doc.getSync().getAnalysisFocus();
        CaseMaterialFactSet set = materialFactQuery.rebuildCaseFactSet(doc.getSessionId(), refs, focus);
        if (doc.getSync() != null && set != null) {
            doc.getSync().setCaseFactSetId(set.caseFactSetId());
        }
    }

    private static NextStepRes response(
            NextStepReq req, long revision, String runId, String status) {
        NextStepRes res = new NextStepRes();
        res.setSessionId(req.getSessionId());
        res.setRevision(revision);
        res.setActionId(req.getActionId());
        res.setAction(req.getAction());
        res.setRunId(runId);
        res.setStatus(status);
        res.setPromptNodes(nodes(req.getAction()));
        return res;
    }

    static List<String> nodes(CaseAnalysisNextStepAction action) {
        return switch (action) {
            case STEP1_NEXT -> List.of("P03");
            case STEP2_NEXT -> List.of("P04", "P05");
            case STEP3_NEXT -> List.of("P06", "P07", "P08", "P09", "P10", "P11");
        };
    }

    private static NextStepRes copy(NextStepRes source, boolean replay) {
        NextStepRes res = new NextStepRes();
        res.setSessionId(source.getSessionId());
        res.setRevision(source.getRevision());
        res.setActionId(source.getActionId());
        res.setAction(source.getAction());
        res.setRunId(source.getRunId());
        res.setStatus(source.getStatus());
        res.setErrorCode(source.getErrorCode());
        res.setErrorMessage(source.getErrorMessage());
        res.setPromptNodes(List.copyOf(source.getPromptNodes()));
        res.setIdempotentReplay(replay);
        return res;
    }

    private static String defaultDownstreamStatus(CaseAnalysisNextStepAction action) {
        return action == CaseAnalysisNextStepAction.STEP2_NEXT ? "SUCCEEDED" : "RUNNING";
    }

    private static LegalAiException normalizeGate(
            Exception exception, CaseAnalysisNextStepAction action) {
        Throwable current = exception;
        for (int depth = 0; current != null && depth < 12; depth++, current = current.getCause()) {
            String message = current.getMessage();
            if (message == null) {
                continue;
            }
            if (message.startsWith("P02_NOT_READY:")) {
                return error(CaseAnalysisErrorCode.P02_NOT_READY, message);
            }
            if (message.startsWith("P03_NOT_READY:")) {
                return error(CaseAnalysisErrorCode.P03_NOT_READY, message);
            }
            if (message.startsWith("P05_NOT_READY:")) {
                return error(CaseAnalysisErrorCode.P05_NOT_READY, message);
            }
            if (message.startsWith("ADMISSION_") || message.startsWith("BLOCKED_QUALITY")) {
                CaseAnalysisErrorCode code = qualityGateCode(message, action);
                return error(code, message);
            }
        }
        return null;
    }

    private static CaseAnalysisErrorCode qualityGateCode(
            String message, CaseAnalysisNextStepAction action) {
        if (message.contains("node=P02")) {
            return CaseAnalysisErrorCode.P02_NOT_READY;
        }
        if (message.contains("node=P03")) {
            return CaseAnalysisErrorCode.P03_NOT_READY;
        }
        if (message.contains("node=P05")) {
            return CaseAnalysisErrorCode.P05_NOT_READY;
        }
        return action == CaseAnalysisNextStepAction.STEP2_NEXT
                ? CaseAnalysisErrorCode.P03_NOT_READY
                : CaseAnalysisErrorCode.P05_NOT_READY;
    }

    private static LegalAiException error(CaseAnalysisErrorCode code, String message) {
        return new LegalAiException(code.name(), message);
    }
}
