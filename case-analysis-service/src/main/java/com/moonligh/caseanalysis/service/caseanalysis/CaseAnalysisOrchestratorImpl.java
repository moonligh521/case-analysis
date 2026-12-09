package com.moonligh.caseanalysis.service.caseanalysis;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.moonligh.caseanalysis.domain.caseanalysis.enums.CaseAnalysisEvalCheckpointEnum;
import com.moonligh.caseanalysis.domain.caseanalysis.enums.CaseAnalysisResultTabEnum;
import com.moonligh.caseanalysis.domain.caseanalysis.enums.CaseAnalysisStatusEnum;
import com.moonligh.caseanalysis.domain.caseanalysis.enums.CaseAnalysisStepEnum;
import com.moonligh.caseanalysis.domain.caseanalysis.model.CaseAnalysisResults;
import com.moonligh.caseanalysis.domain.caseanalysis.model.CaseGuardResult;
import com.moonligh.caseanalysis.domain.caseanalysis.model.CaseDisputeItem;
import com.moonligh.caseanalysis.domain.caseanalysis.model.CaseOrganizeSnapshot;
import com.moonligh.caseanalysis.domain.caseanalysis.model.CaseSyncSnapshot;
import com.moonligh.caseanalysis.domain.caseanalysis.req.DisputeItemRegenReq;
import com.moonligh.caseanalysis.domain.caseanalysis.req.DisputeItemStatusReq;
import com.moonligh.caseanalysis.domain.caseanalysis.req.NextStepReq;
import com.moonligh.caseanalysis.domain.caseanalysis.req.SyncRunReq;
import com.moonligh.caseanalysis.domain.caseanalysis.res.DisputeItemRegenRes;
import com.moonligh.caseanalysis.domain.caseanalysis.res.DisputeItemStatusRes;
import com.moonligh.caseanalysis.domain.caseanalysis.res.OrganizeStartRes;
import com.moonligh.caseanalysis.domain.caseanalysis.res.NextStepRes;
import com.moonligh.caseanalysis.domain.caseanalysis.res.NextStepStatusRes;
import com.moonligh.caseanalysis.domain.caseanalysis.res.SessionDetailRes;
import com.moonligh.caseanalysis.domain.caseanalysis.res.SessionListItem;
import com.moonligh.caseanalysis.domain.caseanalysis.res.SessionListRes;
import com.moonligh.caseanalysis.domain.caseanalysis.res.SessionRunsListRes;
import com.moonligh.caseanalysis.domain.document.res.AttachmentUploadRes;
import com.moonligh.caseanalysis.analysis.execution.ExecutionTraceScope;
import com.moonligh.caseanalysis.common.core.context.TenantContext;
import com.moonligh.caseanalysis.infra.caeval.CaseAnalysisEvalReporter;
import com.moonligh.caseanalysis.service.attachment.AttachmentService;
import com.moonligh.caseanalysis.infra.caseanalysis.CaseAnalysisSessionDocument;
import com.moonligh.caseanalysis.infra.caseanalysis.CaseAnalysisSessionRepository;
import com.moonligh.caseanalysis.infra.export.DocxExportPort;
import com.moonligh.caseanalysis.infra.export.DocxExportResult;
import com.moonligh.caseanalysis.infra.llmusage.CaseAnalysisSessionUsageSummary;
import com.moonligh.caseanalysis.infra.llmusage.LlmUsageAttribution;
import com.moonligh.caseanalysis.infra.llmusage.LlmUsageScope;
import com.moonligh.caseanalysis.service.caseanalysis.logging.CaseAnalysisInvocationLog;
import com.moonligh.caseanalysis.service.caseanalysis.pipeline.CaseAnalysisContext;
import com.moonligh.caseanalysis.service.caseanalysis.pipeline.CaseAnalysisPipelineConfiguration;
import com.moonligh.caseanalysis.service.caseanalysis.pipeline.CaseAnalysisResultComposite;
import com.moonligh.caseanalysis.service.caseanalysis.pipeline.CaseAnalysisStageRunner;
import com.moonligh.caseanalysis.service.caseanalysis.pipeline.DisputeStage;
import com.moonligh.caseanalysis.service.caseanalysis.quality.AdmissionClosureRefresh;
import com.moonligh.caseanalysis.service.caseanalysis.quality.CaseAnalysisRepairJobService;
import com.moonligh.caseanalysis.service.caseanalysis.quality.CaseAnalysisRuntimeVersion;
import com.moonligh.caseanalysis.service.caseanalysis.quality.PartyIdentityVerification;
import com.moonligh.caseanalysis.service.caseanalysis.quality.ClaimLedgerSummaryBuilder;
import com.moonligh.caseanalysis.service.caseanalysis.quality.FactLedgerConflictService;
import com.moonligh.caseanalysis.service.caseanalysis.quality.NodeRunMetricsAggregator;
import com.moonligh.caseanalysis.service.caseanalysis.quality.CaseAnalysisPendingCheckService;
import com.moonligh.caseanalysis.service.caseanalysis.quality.OrganizeFactSeedGuard;
import com.moonligh.caseanalysis.service.caseanalysis.quality.P03Properties;
import com.moonligh.caseanalysis.service.caseanalysis.quality.PartyResolutionService;
import com.moonligh.caseanalysis.service.caseanalysis.quality.QualityEnforcementProperties;
import com.moonligh.caseanalysis.service.caseanalysis.quality.QualitySloBridge;
import com.moonligh.caseanalysis.service.caseanalysis.retrieval.RetrievalTraceAssembler;
import com.moonligh.caseanalysis.service.caseanalysis.slo.AnalysisRunBudget;
import com.moonligh.caseanalysis.service.caseanalysis.slo.AnalysisRunBudgetFactory;
import com.moonligh.caseanalysis.domain.caseanalysis.req.FactLedgerResolveConflictReq;
import com.moonligh.caseanalysis.domain.caseanalysis.req.PartyResolutionConfirmReq;
import com.moonligh.caseanalysis.domain.caseanalysis.req.PartyResolutionRejectReq;
import com.moonligh.caseanalysis.service.caseanalysis.enterprise.CaseKnowledgeProjector;
import com.moonligh.caseanalysis.service.caseanalysis.enterprise.ScenarioCapabilityRegistry;
import java.time.Duration;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ExecutorService;
import lombok.extern.log4j.Log4j2;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

/**
 * 案情分析编排器。
 * <p>对齐流程图：①②③ 状态机串行（人确认门禁）+ 成果区「统一检索 → 五结果并行 → 质检」。
 * {@link CaseAnalysisStageRunner} 跑三阶段；{@link CaseAnalysisResultComposite} 跑五成果+质检。
 */
@Log4j2
@Service
public class CaseAnalysisOrchestratorImpl implements CaseAnalysisOrchestrator {
    private static final ObjectMapper SNAPSHOT_MAPPER = new ObjectMapper().findAndRegisterModules();

    public static final String EXPORT_FILE_NAME = "法律意见分析.docx";

    static final String DISPUTE_DESC_GENERATING = "GENERATING";
    static final String DISPUTE_DESC_READY = "READY";
    static final String DISPUTE_DESC_FAILED = "FAILED";

    private final CaseAnalysisSessionRepository repository;
    private final CaseCauseGate caseCauseGate;
    private final CaseAnalysisSupport support;
    private final CaseAnalysisStageRunner stageRunner;
    private final DisputeStage disputeStage;
    private final CaseAnalysisResultComposite resultComposite;
    private final CaseAnalysisEvalReporter evalReporter;
    private final DocxExportPort exportStorageService;
    private final CaseAnalysisSessionUsageSummary usageSummary;
    private final ExecutorService stageAsyncExecutor;
    private final CaseKnowledgeProjector knowledgeProjector;
    private final ScenarioCapabilityRegistry scenarioCapabilityRegistry;
    private final AttachmentService attachmentService;
    private final CaseAnalysisRepairJobService repairJobService;
    private final MaterialSyncPackResolver materialSyncPackResolver;
    private final P03Properties p03Properties;
    private final PartyResolutionService partyResolutionService = new PartyResolutionService();
    private final FactLedgerConflictService factLedgerConflictService = new FactLedgerConflictService();
    private final ClaimLedgerSummaryBuilder claimLedgerSummaryBuilder = new ClaimLedgerSummaryBuilder();
    private final CaseAnalysisPendingCheckService pendingCheckService;
    private final AnalysisRunBudgetFactory budgetFactory;
    private final QualityEnforcementProperties qualityEnforcementProperties;
    private final CaseAnalysisNextStepService nextStepService;
    private final CaseAnalysisWriteActionCoordinator writeCoordinator;

    @Autowired(required = false)
    private CaseAnalysisRuntimeVersion runtimeVersion;

    @Autowired(required = false)
    private PartyIdentityVerification partyIdentityVerification;

    @Autowired(required = false)
    private AdmissionClosureRefresh admissionClosureRefresh;

    @Autowired(required = false)
    private CanonicalIssueAnalysisService canonicalIssueAnalysisService;

    @Autowired(required = false)
    private ExecutionTraceScope executionTraceScope;

    /** 构造期由 ObjectProvider 赋值；勿再字段注入覆盖。 */
    private com.moonligh.caseanalysis.material.MaterialFactQuery materialFactQuery;

    public CaseAnalysisOrchestratorImpl(
            CaseAnalysisSessionRepository repository,
            CaseCauseGate caseCauseGate,
            CaseAnalysisSupport support,
            CaseAnalysisStageRunner stageRunner,
            DisputeStage disputeStage,
            CaseAnalysisResultComposite resultComposite,
            CaseAnalysisEvalReporter evalReporter,
            DocxExportPort exportStorageService,
            CaseAnalysisSessionUsageSummary usageSummary,
            @Qualifier(CaseAnalysisPipelineConfiguration.STAGE_ASYNC_EXECUTOR) ExecutorService stageAsyncExecutor,
            CaseKnowledgeProjector knowledgeProjector,
            ScenarioCapabilityRegistry scenarioCapabilityRegistry,
            AttachmentService attachmentService,
            CaseAnalysisRepairJobService repairJobService) {
        this(repository, caseCauseGate, support, stageRunner, disputeStage, resultComposite, evalReporter,
                exportStorageService, usageSummary, stageAsyncExecutor, knowledgeProjector, scenarioCapabilityRegistry,
                attachmentService, repairJobService, null, null, null, null, null, null, null, null, null, null, null);
    }

    @Autowired
    public CaseAnalysisOrchestratorImpl(
            CaseAnalysisSessionRepository repository,
            CaseCauseGate caseCauseGate,
            CaseAnalysisSupport support,
            CaseAnalysisStageRunner stageRunner,
            DisputeStage disputeStage,
            CaseAnalysisResultComposite resultComposite,
            CaseAnalysisEvalReporter evalReporter,
            DocxExportPort exportStorageService,
            CaseAnalysisSessionUsageSummary usageSummary,
            @Qualifier(CaseAnalysisPipelineConfiguration.STAGE_ASYNC_EXECUTOR) ExecutorService stageAsyncExecutor,
            CaseKnowledgeProjector knowledgeProjector,
            ScenarioCapabilityRegistry scenarioCapabilityRegistry,
            AttachmentService attachmentService,
            CaseAnalysisRepairJobService repairJobService,
            ObjectProvider<MaterialSyncPackResolver> materialSyncPackResolver,
            ObjectProvider<P03Properties> p03Properties,
            CaseAnalysisPendingCheckService pendingCheckService,
            ObjectProvider<AnalysisRunBudgetFactory> budgetFactory,
            ObjectProvider<QualityEnforcementProperties> qualityEnforcementProperties,
            ObjectProvider<CaseAnalysisSessionRevisionService> revisionService,
            ObjectProvider<CaseAnalysisActionIdempotencyStore> idempotencyStore,
            ObjectProvider<StandaloneInputPackAssembler> inputPackAssembler,
            ObjectProvider<P02ReadinessGate> p02ReadinessGate,
            ObjectProvider<CaseAnalysisWriteActionCoordinator> writeCoordinator,
            ObjectProvider<com.moonligh.caseanalysis.material.MaterialFactQuery> materialFactQueryProvider) {
        this.repository = repository;
        this.caseCauseGate = caseCauseGate;
        this.support = support;
        this.stageRunner = stageRunner;
        this.disputeStage = disputeStage;
        this.resultComposite = resultComposite;
        this.evalReporter = evalReporter;
        this.exportStorageService = exportStorageService;
        this.usageSummary = usageSummary;
        this.stageAsyncExecutor = stageAsyncExecutor;
        this.knowledgeProjector = knowledgeProjector;
        this.scenarioCapabilityRegistry = scenarioCapabilityRegistry;
        this.attachmentService = attachmentService;
        this.repairJobService = repairJobService;
        this.materialSyncPackResolver = materialSyncPackResolver == null
                ? null
                : materialSyncPackResolver.getIfAvailable();
        P03Properties props = p03Properties == null ? null : p03Properties.getIfAvailable();
        this.p03Properties = props == null ? defaultP03Properties() : props;
        this.pendingCheckService = pendingCheckService;
        this.budgetFactory = budgetFactory == null ? null : budgetFactory.getIfAvailable();
        QualityEnforcementProperties q =
                qualityEnforcementProperties == null ? null : qualityEnforcementProperties.getIfAvailable();
        this.qualityEnforcementProperties = q == null ? new QualityEnforcementProperties() : q;
        CaseAnalysisSessionRevisionService revisions =
                revisionService == null ? null : revisionService.getIfAvailable();
        CaseAnalysisActionIdempotencyStore actions =
                idempotencyStore == null ? null : idempotencyStore.getIfAvailable();
        StandaloneInputPackAssembler assembler =
                inputPackAssembler == null ? null : inputPackAssembler.getIfAvailable();
        P02ReadinessGate readinessGate =
                p02ReadinessGate == null ? null : p02ReadinessGate.getIfAvailable();
        if (inputPackAssembler != null && assembler == null) {
            throw new IllegalStateException("StandaloneInputPackAssembler bean 缺失");
        }
        if (p02ReadinessGate != null && readinessGate == null) {
            throw new IllegalStateException("P02ReadinessGate bean 缺失");
        }
        // 必须用 ObjectProvider：字段 @Autowired 在构造完成后才注入，构造期读字段恒为 null。
        this.materialFactQuery = materialFactQueryProvider == null
                ? null
                : materialFactQueryProvider.getIfAvailable();
        this.nextStepService = new CaseAnalysisNextStepService(
                repository,
                revisions == null ? new CaseAnalysisSessionRevisionService() : revisions,
                actions == null ? new InMemoryCaseAnalysisActionIdempotencyStore() : actions,
                this::startNextStepAction,
                this::reconcileNextStepState,
                this.qualityEnforcementProperties,
                assembler,
                readinessGate,
                this.materialFactQuery,
                attachmentService);
        CaseAnalysisWriteActionCoordinator coordinator =
                writeCoordinator == null ? null : writeCoordinator.getIfAvailable();
        this.writeCoordinator = coordinator == null
                ? new CaseAnalysisWriteActionCoordinator(
                        repository, new InMemoryCaseAnalysisWriteActionStore(), SNAPSHOT_MAPPER)
                : coordinator;
    }

    @jakarta.annotation.PostConstruct
    void bindExecutionTrace() {
        if (nextStepService != null) {
            nextStepService.setExecutionTraceScope(executionTraceScope);
        }
    }

    private static P03Properties defaultP03Properties() {
        P03Properties p = new P03Properties();
        p.setV2Enabled(true);
        p.setAsyncOrganizeEnabled(true);
        return p;
    }

    @Override
    public String createSession() {
        String sessionId = repository.create();
        if (runtimeVersion != null) {
            CaseAnalysisSessionDocument doc = requireSession(sessionId);
            doc.setRuntimeVersion(new LinkedHashMap<>(runtimeVersion.snapshot()));
            repository.update(doc);
        }
        log.info("创建案情分析会话，sessionId={}", sessionId);
        return sessionId;
    }

    @Override
    public SessionListRes list(int limit) {
        int size = Math.min(Math.max(limit, 1), 100);
        SessionListRes res = new SessionListRes();
        res.setItems(new ArrayList<>(repository.listItems(size)));
        res.setTotal(res.getItems().size());
        return res;
    }

    /** 第一步同步案情尚未落库时不进入历史列表。 */
    static boolean visibleInHistory(CaseAnalysisSessionDocument doc) {
        return doc != null && doc.getSync() != null;
    }

    @Override
    public SessionDetailRes detail(String sessionId) {
        requireId(sessionId);
        CaseAnalysisSessionDocument doc = requireSession(sessionId);
        return toDetail(doc);
    }

    @Override
    public NextStepStatusRes nextStepStatus(String sessionId) {
        requireId(sessionId);
        return repository.findNextStepStatus(sessionId)
                .orElseThrow(() -> new IllegalArgumentException("会话不存在"));
    }

    @Override
    public NextStepRes nextStep(NextStepReq req) {
        if (req != null
                && req.getAction() == com.moonligh.caseanalysis.domain.caseanalysis.enums.CaseAnalysisNextStepAction.STEP3_NEXT) {
            validateCanonicalReadinessIfPresent(requireSession(req.getSessionId()));
        }
        return nextStepService.nextStep(req);
    }

    private CaseAnalysisNextStepExecution startNextStepAction(
            String sessionId,
            com.moonligh.caseanalysis.domain.caseanalysis.enums.CaseAnalysisNextStepAction action,
            String actionId,
            String runId) {
        String status = switch (action) {
            case STEP1_NEXT -> {
                startOrganize(sessionId);
                yield "RUNNING";
            }
            case STEP2_NEXT -> {
                runDisputes(sessionId);
                yield "SUCCEEDED";
            }
            case STEP3_NEXT -> {
                validateCanonicalReadinessIfPresent(requireSession(sessionId));
                submitResultsRunAsync(sessionId, null, actionId);
                yield "RUNNING";
            }
        };
        return new CaseAnalysisNextStepExecution(status);
    }

    void reconcileNextStepState(CaseAnalysisSessionDocument doc) {
        int reconciledJobs = repairJobService.reconcileStaleJobs(doc, Duration.ofMinutes(20));
        boolean durableResultsJob = "RESULTS".equals(doc.getAsyncJobType())
                && ("PENDING".equals(doc.getAsyncJobStatus()) || "CLAIMED".equals(doc.getAsyncJobStatus()));
        int reconciledRuns = durableResultsJob
                ? 0 : CaseAnalysisNodeRunSupport.reconcileStaleRuns(doc, Duration.ofMinutes(20));
        boolean staleClaim = !durableResultsJob
                && "RUNNING".equals(doc.getNextStepActionStatus())
                && doc.getNextStepClaimedAtMs() != null
                && System.currentTimeMillis() - doc.getNextStepClaimedAtMs()
                        > CaseAnalysisNextStepService.CLAIM_TIMEOUT_MS;
        boolean recoveredStaleState = reconciledJobs > 0 || reconciledRuns > 0 || staleClaim;
        boolean unlocked = CaseAnalysisStatusEnum.RUNNING.getCode().equals(doc.getStatus())
                && recoveredStaleState
                && repairJobService.findActive(doc) == null
                && CaseAnalysisNodeRunSupport.activeRuns(doc).isEmpty();
        if (unlocked) {
            doc.setStatus(CaseAnalysisStatusEnum.READY.getCode());
            doc.setErrorMessage(null);
        }
        if (recoveredStaleState) {
            repository.update(doc);
        }
    }

    @Override
    public SessionDetailRes removeAttachment(
            com.moonligh.caseanalysis.domain.caseanalysis.req.AttachmentRemoveReq req) {
        requireId(req.getSessionId());
        if (!StringUtils.hasText(req.getAttachmentId())) {
            throw new IllegalArgumentException("附件不能为空");
        }
        return writeCoordinator.executeExternal(
                req, CaseAnalysisRevisionLayer.INPUT, "ATTACHMENT_REMOVE", req, true,
                Boolean.class, SessionDetailRes.class,
                actionId -> {
                    attachmentService.cancelForAnalysis(req.getAttachmentId().trim());
                    return Boolean.TRUE;
                },
                (doc, ignored) -> {
        String id = req.getAttachmentId().trim();
        List<String> ids = doc.getAttachmentIds() == null ? new ArrayList<>() : new ArrayList<>(doc.getAttachmentIds());
        if (!ids.removeIf(id::equals)) {
            return toDetail(doc);
        }
        doc.setAttachmentIds(ids);
        // 已生成的同步、梳理、争点和成果都可能消费过该附件，不能继续展示或复用。
        if (doc.getSync() != null) {
            clearDownstream(doc, CaseAnalysisStepEnum.SYNC);
            doc.setSync(null);
            doc.setStep(CaseAnalysisStepEnum.SYNC.getCode());
        }
        log.info("从案情分析会话移除附件 sessionId={}, attachmentId={}", req.getSessionId(), id);
        return toDetail(doc);
                });
    }

    @Override
    public SessionRunsListRes listRuns(String sessionId) {
        requireId(sessionId);
        CaseAnalysisSessionDocument doc = requireSession(sessionId);
        SessionRunsListRes res = new SessionRunsListRes();
        res.setSessionId(doc.getSessionId());
        res.setItems(CaseAnalysisNodeRunSupport.listRuns(doc));
        return res;
    }

    @Override
    public void delete(com.moonligh.caseanalysis.domain.caseanalysis.req.CaseDeleteReq req) {
        requireId(req.getSessionId());
        writeCoordinator.executeDelete(req);
        log.info("删除案情分析会话，sessionId={}", req.getSessionId());
    }

    void saveSync(String sessionId, CaseSyncSnapshot snapshot) {
        requireId(sessionId);
        if (snapshot == null) {
            throw new IllegalArgumentException("快照不能为空");
        }
        CaseAnalysisSessionDocument doc = requireSession(sessionId);
        assertRunnable(doc);
        clearDownstream(doc, CaseAnalysisStepEnum.SYNC);
        doc.setSync(snapshot);
        doc.setStep(CaseAnalysisStepEnum.SYNC.getCode());
        doc.setStatus(CaseAnalysisStatusEnum.READY.getCode());
        support.refreshTitle(doc, snapshot.getSummary());
        repository.update(doc);
        // 以律师确认后的快照评测，避免把可编辑的 AI 草稿误计为交付质量。
        evalReporter.reportAsync(
                doc.getSessionId(),
                CaseAnalysisEvalCheckpointEnum.SYNC,
                evalPayload("trigger", "SYNC_CONFIRMED", "summary", snapshot.getSummary(),
                        "attachmentDigest", snapshot.getAttachmentDigest()),
                snapshot,
                null);
    }

    void saveOrganize(String sessionId, CaseOrganizeSnapshot snapshot) {
        requireId(sessionId);
        if (snapshot == null) {
            throw new IllegalArgumentException("快照不能为空");
        }
        CaseOrganizeSnapshot normalized = caseCauseGate.normalize(snapshot, true, null, false);
        OrganizeFactSeedGuard.apply(normalized);
        CaseAnalysisSessionDocument doc = requireSession(sessionId);
        assertRunnable(doc);
        clearDownstream(doc, CaseAnalysisStepEnum.ORGANIZE);
        doc.setOrganize(normalized);
        // 人工修订梳理后立即重建企业知识图谱，避免 P04 继续使用旧的场景/要件判断。
        var graph = knowledgeProjector.project(doc.getSessionId(), doc.getSync(), normalized);
        scenarioCapabilityRegistry.enrich(graph);
        if (pendingCheckService != null) {
            pendingCheckService.reconcile(normalized, graph);
        }
        doc.setKnowledgeGraph(graph);
        doc.setStep(CaseAnalysisStepEnum.ORGANIZE.getCode());
        doc.setStatus(CaseAnalysisStatusEnum.READY.getCode());
        repository.update(doc);
        // P03 的测评输入必须是已确认的同步稿，而不是生成前的临时上下文。
        evalReporter.reportAsync(
                doc.getSessionId(),
                CaseAnalysisEvalCheckpointEnum.ORGANIZE,
                evalPayload("trigger", "ORGANIZE_CONFIRMED", "sync", doc.getSync()),
                normalized,
                null);
    }

    void saveDisputes(String sessionId, List<CaseDisputeItem> disputes) {
        requireId(sessionId);
        CaseAnalysisSessionDocument doc = requireSession(sessionId);
        assertRunnable(doc);
        boolean canonical = canonicalIssueAnalysisService != null
                && doc.getAnalysisIssues() != null
                && !doc.getAnalysisIssues().isEmpty();
        if (canonical) {
            String target = doc.getAnalysisIssues().get(0).getIssueId();
            support.invalidateAfterDisputeRegen(doc);
            canonicalIssueAnalysisService.rebindAfterRevisionAdvance(doc, target);
            canonicalIssueAnalysisService.applySavedDisputes(doc, disputes);
        } else {
            if (disputes == null || disputes.isEmpty()) {
                throw new IllegalArgumentException("争议焦点不能为空");
            }
            clearDownstream(doc, CaseAnalysisStepEnum.DISPUTE);
            doc.setDisputes(new ArrayList<>(disputes));
        }
        doc.setStep(CaseAnalysisStepEnum.DISPUTE.getCode());
        doc.setStatus(CaseAnalysisStatusEnum.READY.getCode());
        repository.update(doc);
        // 焦点可能被律师增删改，只有确认稿才代表下一阶段真正使用的输入。
        evalReporter.reportAsync(
                doc.getSessionId(),
                CaseAnalysisEvalCheckpointEnum.DISPUTE,
                evalPayload("trigger", "DISPUTES_CONFIRMED", "organize", doc.getOrganize()),
                doc.getDisputes(),
                null);
    }

    /** 三阶段①：运行同步案情 */
    CaseSyncSnapshot runSync(SyncRunReq req) {
        return runSyncInternal(req, null);
    }

    CaseSyncSnapshot runSyncFromRepair(SyncRunReq req, String repairJobId) {
        return runSyncInternal(req, repairJobId);
    }

    private CaseSyncSnapshot runSyncInternal(SyncRunReq req, String repairJobId) {
        if (req == null || !StringUtils.hasText(req.getSessionId())) {
            throw new IllegalArgumentException("会话不能为空");
        }
        CaseAnalysisSessionDocument doc = requireSession(req.getSessionId());
        assertRunnableForRepair(doc, repairJobId);
        return runWithSessionScope(doc, () -> {
            try {
                CaseAnalysisInvocationLog.stageWithSession(
                        req.getSessionId(),
                        "①同步案情",
                        "API开始",
                        "summaryChars="
                                + (req.getSummary() == null ? 0 : req.getSummary().length())
                                + " attachments="
                                + (req.getAttachmentPacks() == null ? 0 : req.getAttachmentPacks().size()));
                CaseAnalysisContext ctx = newContext(doc);
                ctx.setSyncReq(req);
                stageRunner.run(CaseAnalysisStepEnum.SYNC, ctx);
                // P02 成功后启动全局预算；P01 OCR 不计时
                QualitySloBridge.startBudgetAfterP02(budgetFactory, doc);
                repository.update(doc);
                usageSummary.refresh(doc.getSessionId(), doc.getAttachmentIds(), false);
                return doc.getSync();
            } catch (Exception e) {
                restoreReady(doc);
                throw new IllegalStateException("同步案情失败：" + e.getMessage(), e);
            }
        });
    }

    /** 三阶段②：运行案情梳理（状态机门禁：须已有同步确认底稿） */
    CaseOrganizeSnapshot runOrganize(String sessionId) {
        return runOrganizeInternal(sessionId, null);
    }

    CaseOrganizeSnapshot runOrganizeFromRepair(String sessionId, String repairJobId) {
        return runOrganizeInternal(sessionId, repairJobId);
    }

    private CaseOrganizeSnapshot runOrganizeInternal(String sessionId, String repairJobId) {
        requireId(sessionId);
        CaseAnalysisSessionDocument doc = requireSession(sessionId);
        assertRunnableForRepair(doc, repairJobId);
        CaseAnalysisStageRunner.assertPrerequisite(CaseAnalysisStepEnum.ORGANIZE, doc);
        return runWithSessionScope(doc, () -> {
            try {
                CaseAnalysisInvocationLog.stageWithSession(sessionId, "②案情梳理", "API开始", "调用 OrganizeStage/P03");
                QualitySloBridge.requireLatestNodeQuality(qualityEnforcementProperties, doc, "P01");
                QualitySloBridge.requireLatestNodeQuality(qualityEnforcementProperties, doc, "P02");
                stageRunner.run(CaseAnalysisStepEnum.ORGANIZE, newContext(doc));
                // 材料不足：ready=false 时允许返回组织结果，由下游门禁阻断 P06–P10
                if (doc.getOrganize() == null || Boolean.TRUE.equals(doc.getOrganize().getCanRunDownstream())) {
                    QualitySloBridge.requireLatestNodeQuality(qualityEnforcementProperties, doc, "P03");
                }
                usageSummary.refresh(doc.getSessionId(), doc.getAttachmentIds(), false);
                return doc.getOrganize();
            } catch (Exception e) {
                restoreReady(doc);
                throw new IllegalStateException("案情梳理失败：" + e.getMessage(), e);
            }
        });
    }

    OrganizeStartRes startOrganize(String sessionId) {
        requireId(sessionId);
        if (!p03Properties.isAsyncOrganizeEnabled()) {
            runOrganize(sessionId);
            OrganizeStartRes res = new OrganizeStartRes();
            res.setSessionId(sessionId);
            res.setStatus("READY");
            res.setRunId("");
            return res;
        }
        CaseAnalysisSessionDocument doc = requireSession(sessionId);
        assertRunnable(doc);
        CaseAnalysisStageRunner.assertPrerequisite(CaseAnalysisStepEnum.ORGANIZE, doc);
        markRunning(doc);
        LlmUsageAttribution attr = LlmUsageAttribution.session(sessionId);
        try {
            stageAsyncExecutor.execute(LlmUsageScope.wrap(() -> executeOrganizeAsync(sessionId, attr)));
        } catch (Exception e) {
            markFailed(doc, "案情梳理任务队列已满，请稍后再试");
            throw new IllegalStateException("案情梳理任务提交失败：" + e.getMessage(), e);
        }
        OrganizeStartRes res = new OrganizeStartRes();
        res.setSessionId(sessionId);
        res.setRunId("");
        res.setStatus("RUNNING");
        return res;
    }

    private void executeOrganizeAsync(String sessionId, LlmUsageAttribution attr) {
        LlmUsageScope.runWith(attr, () -> {
            CaseAnalysisSessionDocument doc = requireSession(sessionId);
            String actionId = doc.getNextStepActionId();
            usageSummary.seedFromDb(sessionId);
            try {
                runWithSessionScope(doc, () -> {
                    if (requiresLegacyInputQuality(doc)) {
                        QualitySloBridge.requireLatestNodeQuality(qualityEnforcementProperties, doc, "P01");
                        QualitySloBridge.requireLatestNodeQuality(qualityEnforcementProperties, doc, "P02");
                    }
                    stageRunner.run(CaseAnalysisStepEnum.ORGANIZE, newContext(doc));
                    if (doc.getOrganize() == null || Boolean.TRUE.equals(doc.getOrganize().getCanRunDownstream())) {
                        QualitySloBridge.requireLatestNodeQuality(qualityEnforcementProperties, doc, "P03");
                    }
                    usageSummary.refresh(sessionId, doc.getAttachmentIds(), false);
                    return null;
                });
                nextStepService.completeAsyncAction(sessionId, actionId, true, null, null);
            } catch (Exception e) {
                restoreReady(requireSession(sessionId));
                nextStepService.completeAsyncAction(
                        sessionId, actionId, false, "P03_NOT_READY", e.getMessage());
                log.error("②案情梳理后台失败 sessionId={}", sessionId, e);
            }
        });
    }

    static boolean requiresLegacyInputQuality(CaseAnalysisSessionDocument doc) {
        return doc == null || doc.getStandaloneInputPack() == null;
    }

    /** P11 repair 专用梳理入口。 */
    List<CaseDisputeItem> runDisputes(String sessionId) {
        return runDisputesInternal(sessionId, null);
    }

    List<CaseDisputeItem> runDisputesFromRepair(String sessionId, String repairJobId) {
        return runDisputesInternal(sessionId, repairJobId);
    }

    private List<CaseDisputeItem> runDisputesInternal(String sessionId, String repairJobId) {
        requireId(sessionId);
        CaseAnalysisSessionDocument doc = requireSession(sessionId);
        assertRunnableForRepair(doc, repairJobId);
        CaseAnalysisStageRunner.assertPrerequisite(CaseAnalysisStepEnum.DISPUTE, doc);
        requireDisputeReadiness(doc, qualityEnforcementProperties);
        return runWithSessionScope(doc, () -> {
            try {
                CaseAnalysisNodeRunSupport.supersedeActive(doc, "DISPUTE");
                CaseAnalysisInvocationLog.stageWithSession(sessionId, "③争议焦点", "API开始", "调用 DisputeStage/P04+P05");
                // BLOCK：上游 P03 质量失败则不启动 P04/P05
                QualitySloBridge.requireLatestNodeQuality(qualityEnforcementProperties, doc, "P03");
                stageRunner.run(CaseAnalysisStepEnum.DISPUTE, newContext(doc));
                QualitySloBridge.requireLatestNodeQuality(qualityEnforcementProperties, doc, "P05");
                usageSummary.refresh(doc.getSessionId(), doc.getAttachmentIds(), false);
                return doc.getDisputes();
            } catch (Exception e) {
                restoreReady(doc);
                throw new IllegalStateException("争议焦点生成失败：" + e.getMessage(), e);
            }
        });
    }

    @Override
    public DisputeItemRegenRes regenDisputeItem(DisputeItemRegenReq req) {
        if (req == null || !StringUtils.hasText(req.getSessionId())) {
            throw new IllegalArgumentException("会话不能为空");
        }
        if (!StringUtils.hasText(req.getDisputeId())) {
            throw new IllegalArgumentException("disputeId 不能为空");
        }
        java.util.concurrent.atomic.AtomicReference<String> committedRunId =
                new java.util.concurrent.atomic.AtomicReference<>();
        DisputeItemRegenRes coordinated = writeCoordinator.executePure(
                req, CaseAnalysisRevisionLayer.ISSUE, "DISPUTE_ITEM_REGEN", req,
                false, DisputeItemRegenRes.class, doc -> {
        assertItemRegenRunnable(doc);
        CaseDisputeItem focus = requireDisputeItem(doc, req.getDisputeId());
        validateCanonicalRegenReady(doc, focus);
        if (StringUtils.hasText(req.getTitle())) {
            focus.setTitle(req.getTitle().trim());
        }
        String runId = CaseAnalysisNodeRunSupport.start(
                doc, "DISPUTE", "P05", "disputeId=" + req.getDisputeId());
        focus.setDescriptionStatus(DISPUTE_DESC_GENERATING);
        focus.setDescriptionMessage(null);
        focus.setActiveRunId(runId);
        committedRunId.set(runId);

        DisputeItemRegenRes res = new DisputeItemRegenRes();
        res.setRunId(runId);
        res.setDisputeId(req.getDisputeId());
        res.setDescriptionStatus(DISPUTE_DESC_GENERATING);
        return res;
                });
        if (committedRunId.get() != null) {
            String runId = committedRunId.get();
            LlmUsageAttribution attr = LlmUsageAttribution.session(req.getSessionId());
            stageAsyncExecutor.execute(LlmUsageScope.wrap(
                    () -> executeItemRegenAsync(req.getSessionId(), req.getDisputeId(), runId, attr)));
        }
        return coordinated;
    }

    @Override
    public DisputeItemStatusRes disputeItemStatus(DisputeItemStatusReq req) {
        if (req == null || !StringUtils.hasText(req.getSessionId())) {
            throw new IllegalArgumentException("会话不能为空");
        }
        if (!StringUtils.hasText(req.getDisputeId())) {
            throw new IllegalArgumentException("disputeId 不能为空");
        }
        CaseAnalysisSessionDocument doc = requireSession(req.getSessionId());
        CaseDisputeItem item = requireDisputeItem(doc, req.getDisputeId());
        if (StringUtils.hasText(req.getRunId())
                && StringUtils.hasText(item.getActiveRunId())
                && !req.getRunId().equals(item.getActiveRunId())) {
            throw new IllegalArgumentException("runId 与当前任务不一致");
        }
        DisputeItemStatusRes res = new DisputeItemStatusRes();
        res.setRunId(StringUtils.hasText(item.getActiveRunId()) ? item.getActiveRunId() : req.getRunId());
        res.setDisputeId(item.getId());
        res.setDescriptionStatus(item.getDescriptionStatus());
        res.setElaboration(item.getElaboration());
        res.setDescriptionMessage(item.getDescriptionMessage());
        res.setRetryable(DISPUTE_DESC_FAILED.equals(item.getDescriptionStatus()));
        return res;
    }

    /** 成果组合：整页生成（检索 → 并行五结果 → 质检），同步阻塞 */
    CaseAnalysisResults runResults(String sessionId) {
        return runResultComposite(sessionId, null);
    }

    /** 异步启动④，HTTP 立即返回（避免长连接超时） */
    SessionDetailRes startResultsRun(String sessionId) {
        submitResultsRunAsync(sessionId, null, null);
        return detail(sessionId);
    }

    SessionDetailRes startResultsRunFromRepair(String sessionId, String repairJobId) {
        return startRegenTabFromRepair(sessionId, null, repairJobId);
    }

    /** 成果组合：仅重跑指定 Tab（仍 join 后质检），同步阻塞 */
    CaseAnalysisResults regenTab(String sessionId, Integer tabCode) {
        if (CaseAnalysisResultTabEnum.getByCode(tabCode) == null) {
            throw new IllegalArgumentException("非法 tab：" + tabCode);
        }
        return runResultComposite(sessionId, tabCode);
    }

    /** 异步启动单 Tab 重跑 */
    @Override
    public SessionDetailRes startRegenTab(
            com.moonligh.caseanalysis.domain.caseanalysis.req.ResultsRegenReq req) {
        if (CaseAnalysisResultTabEnum.getByCode(req.getTab()) == null) {
            throw new IllegalArgumentException("非法 tab：" + req.getTab());
        }
        SessionDetailRes coordinated = writeCoordinator.executePure(
                req, CaseAnalysisRevisionLayer.ISSUE, "RESULTS_REGEN", req,
                false, SessionDetailRes.class, doc -> {
                    validateResultsPrerequisites(doc);
                    prepareResultsRun(doc, req.getTab());
                    setRunning(doc);
                    registerResultsJob(doc, req.getActionId(), req.getTab());
                    return toDetail(doc);
                });
        kickResultsJob(req.getSessionId(), req.getActionId(), req.getTab(), null);
        return coordinated;
    }

    /**
     * 公开入口会拒绝 REPAIRING 会话；repair worker 已经持有 job 所以必须走此受限入口，
     * 否则会出现“当前会话正在定向修复中”而修复任务无法启动自身 child run 的自锁。
     */
    SessionDetailRes startRegenTabFromRepair(String sessionId, Integer tabCode, String repairJobId) {
        if (tabCode != null && CaseAnalysisResultTabEnum.getByCode(tabCode) == null) {
            throw new IllegalArgumentException("非法 tab：" + tabCode);
        }
        CaseAnalysisSessionDocument doc = requireSession(sessionId);
        if (!StringUtils.hasText(repairJobId) || !repairJobId.equals(doc.getActiveRepairJobId())) {
            throw new IllegalStateException("repair job 不拥有当前会话：" + repairJobId);
        }
        if (repairJobService.findActive(doc) == null) {
            throw new IllegalStateException("repair job 不处于运行状态：" + repairJobId);
        }
        validateResultsPrerequisites(doc);
        prepareResultsRun(doc, tabCode);
        markRunning(doc);
        LlmUsageAttribution attr = LlmUsageAttribution.session(sessionId);
        try {
            stageAsyncExecutor.execute(LlmUsageScope.wrap(
                    () -> executeResultsRunAsync(sessionId, tabCode, attr, null)));
        } catch (Exception e) {
            markFailed(requireSession(sessionId), "定向修复任务队列已满，请稍后再试");
            throw new IllegalStateException("定向修复任务提交失败：" + e.getMessage(), e);
        }
        return detail(sessionId);
    }

    CaseGuardResult runQualityAuditFromRepair(String sessionId, String repairJobId) {
        CaseAnalysisSessionDocument doc = requireSession(sessionId);
        assertRunnableForRepair(doc, repairJobId);
        if (doc.getResults() == null) {
            throw new IllegalStateException("repair 二次质检缺少成果快照");
        }
        CaseGuardResult guard = resultComposite.reAuditFromRepair(doc, repairJobId);
        repository.update(doc);
        return guard;
    }

    @Override
    public SessionDetailRes reAuditResults(
            com.moonligh.caseanalysis.domain.caseanalysis.req.ResultsReAuditReq req) {
        requireId(req.getSessionId());
        return writeCoordinator.executePure(
                req, CaseAnalysisRevisionLayer.ISSUE, "RESULTS_REAUDIT", req,
                false, SessionDetailRes.class, doc -> {
                    if (doc.getResults() == null) {
                        throw new IllegalStateException("P11 重审缺少成果快照");
                    }
                    resultComposite.reAuditCoordinated(doc);
                    return toDetail(doc);
                });
    }

    @Override
    public DocxExportResult exportResults(
            com.moonligh.caseanalysis.domain.caseanalysis.req.ResultsExportReq req) {
        requireId(req.getSessionId());
        return writeCoordinator.executePure(
                req, CaseAnalysisRevisionLayer.ISSUE, "RESULTS_EXPORT", req,
                false, DocxExportResult.class, doc -> {
                    if (doc.getResults() == null) {
                        throw new IllegalArgumentException("请先完成分析成果生成");
                    }
                    var job = enqueueExportJob(doc);
                    if ("SUCCEEDED".equals(job.getStatus()) && job.getDownloadUrl() != null) {
                        return new DocxExportResult(
                                job.getStorageKey(), job.getFileName(), job.getDownloadUrl(),
                                job.getExpireSeconds(), "SUCCEEDED", job.getExportId());
                    }
                    return DocxExportResult.pending(job.getExportId(), EXPORT_FILE_NAME);
                });
    }

    @Override
    public com.moonligh.caseanalysis.domain.caseanalysis.model.ExportOutboxRecord exportStatus(
            com.moonligh.caseanalysis.domain.caseanalysis.req.ExportStatusReq req) {
        requireId(req.getSessionId());
        if (!StringUtils.hasText(req.getExportId())) {
            throw new IllegalArgumentException("exportId 不能为空");
        }
        CaseAnalysisSessionDocument doc = requireSession(req.getSessionId());
        return (doc.getExportOutbox() == null
                ? java.util.List.<com.moonligh.caseanalysis.domain.caseanalysis.model.ExportOutboxRecord>of()
                : doc.getExportOutbox()).stream()
                .filter(item -> req.getExportId().equals(item.getExportId()))
                .findFirst()
                .orElseThrow(() -> new IllegalArgumentException("导出任务不存在：" + req.getExportId()));
    }

    private com.moonligh.caseanalysis.domain.caseanalysis.model.ExportOutboxRecord enqueueExportJob(CaseAnalysisSessionDocument doc) {
        String revision = String.valueOf(doc.getResultVersion() == null ? 0 : doc.getResultVersion());
        var jobs = doc.getExportOutbox();
        if (jobs == null) { jobs = new ArrayList<>(); doc.setExportOutbox(jobs); }
        for (var job : jobs) {
            if (!revision.equals(job.getResultVersion())) continue;
            if ("SUCCEEDED".equals(job.getStatus()) && job.getDownloadUrl() != null) {
                return job;
            }
            if ("PENDING".equals(job.getStatus()) || "PROCESSING".equals(job.getStatus()) || "RETRY_PENDING".equals(job.getStatus())) {
                return job;
            }
            if ("FAILED".equals(job.getStatus())) {
                job.setStatus("PENDING");
                job.setAttempts(0);
                job.setLastError(null);
                job.setNextRetryAt(null);
                job.setUpdatedAt(LocalDateTime.now());
                return job;
            }
        }
        var job = new com.moonligh.caseanalysis.domain.caseanalysis.model.ExportOutboxRecord();
        job.setExportId(UUID.randomUUID().toString());
        job.setStatus("PENDING");
        job.setAttempts(0);
        job.setResultVersion(revision);
        job.setFileName(EXPORT_FILE_NAME);
        job.setCreatedAt(LocalDateTime.now());
        job.setUpdatedAt(LocalDateTime.now());
        jobs.add(job);
        return job;
    }

    private com.moonligh.caseanalysis.domain.caseanalysis.model.ExportOutboxRecord prepareExportJob(CaseAnalysisSessionDocument doc) {
        return enqueueExportJob(doc);
    }

    @Override
    public SessionDetailRes confirmPartyResolution(PartyResolutionConfirmReq req) {
        requireId(req.getSessionId());
        return writeCoordinator.executePure(
                req, CaseAnalysisRevisionLayer.FACT, "PARTY_CONFIRM", req,
                true, SessionDetailRes.class, doc -> {
                    partyResolutionService.confirm(doc, req);
                    return toDetail(doc);
                });
    }

    @Override
    public SessionDetailRes rejectPartyResolution(PartyResolutionRejectReq req) {
        requireId(req.getSessionId());
        return writeCoordinator.executePure(
                req, CaseAnalysisRevisionLayer.FACT, "PARTY_REJECT", req,
                true, SessionDetailRes.class, doc -> {
                    partyResolutionService.reject(doc, req);
                    return toDetail(doc);
                });
    }

    @Override
    public SessionDetailRes resolvePartyIdentity(
            com.moonligh.caseanalysis.domain.caseanalysis.req.PartyIdentityResolveReq req) {
        if (req == null) {
            throw new IllegalArgumentException("请求不能为空");
        }
        requireId(req.getSessionId());
        if (partyIdentityVerification == null) {
            throw new IllegalStateException("主体核验服务未启用");
        }
        return writeCoordinator.executePure(
                req, CaseAnalysisRevisionLayer.FACT, "PARTY_IDENTITY_RESOLVE", req,
                true, SessionDetailRes.class, doc -> {
        var task = partyIdentityVerification.resolve(
                doc, req.getTaskId(), req.getAction(), req.getOperator(), req.getReason(), req.getEvidenceIds());
        // 人工结论后刷新前置阻断态：无 pending 任务则清 terminal；否则保持
        boolean stillPending = doc.getPartyIdentityTasks() != null
                && doc.getPartyIdentityTasks().stream()
                        .anyMatch(t -> t != null
                                && t.getStatus()
                                        == com.moonligh.caseanalysis.domain.caseanalysis.enums.PartyVerificationStatus
                                                .PENDING_MANUAL);
        if (!stillPending
                && doc.getOrganize() != null
                && Boolean.FALSE.equals(doc.getOrganize().getCanRunDownstream())) {
            // 仍需重跑 P03 才能 READY；仅更新 manualTaskIds
            doc.setManualTaskIds(List.of());
        } else if (stillPending) {
            com.moonligh.caseanalysis.service.caseanalysis.quality.PreBlockTerminal.apply(
                    doc,
                    doc.getOrganize() == null || !StringUtils.hasText(doc.getOrganize().getReadinessCode())
                            ? "MANUAL_VERIFY_REQUIRED"
                            : doc.getOrganize().getReadinessCode());
        }
        support.advanceFactRevision(doc);
        log.info(
                "主体核验动作 sessionId={} taskId={} action={} status={}",
                req.getSessionId(),
                req.getTaskId(),
                req.getAction(),
                task.getStatus());
        return toDetail(doc);
                });
    }

    @Override
    public SessionDetailRes resolveFactConflict(FactLedgerResolveConflictReq req) {
        requireId(req.getSessionId());
        return writeCoordinator.executePure(
                req, CaseAnalysisRevisionLayer.FACT, "FACT_CONFLICT_RESOLVE", req,
                true, SessionDetailRes.class, doc -> {
                    factLedgerConflictService.resolve(doc, req);
                    support.advanceFactRevision(doc);
                    return toDetail(doc);
                });
    }

    private void executeItemRegenAsync(String sessionId, String disputeId, String runId, LlmUsageAttribution attr) {
        LlmUsageScope.runWith(attr, () -> {
            CaseAnalysisSessionDocument persisted = requireSession(sessionId);
            int expectedVersion = persisted.getRowVersion() == null ? 0 : persisted.getRowVersion();
            CaseAnalysisSessionDocument doc = detachedCopy(persisted);
            usageSummary.seedFromDb(sessionId);
            CaseDisputeItem focus = requireDisputeItem(doc, disputeId);
            try {
                CaseDisputeItem updated = disputeStage.elaborateSingle(doc, focus);
                if (updated == null || !StringUtils.hasText(updated.getElaboration())) {
                    recordItemRegenFailure(
                            sessionId, disputeId, runId, "ELAB_EMPTY", "阐述生成失败，请重试");
                    return;
                }
                applyElaboration(focus, updated);
                support.invalidateAfterDisputeRegen(doc);
                if (canonicalIssueAnalysisService != null
                        && StringUtils.hasText(focus.getCanonicalIssueId())) {
                    canonicalIssueAnalysisService.rebindAfterRevisionAdvance(
                            doc, focus.getCanonicalIssueId());
                }
                focus.setDescriptionStatus(DISPUTE_DESC_READY);
                focus.setDescriptionMessage(null);
                focus.setActiveRunId(null);
                CaseAnalysisNodeRunSupport.succeed(doc, runId, Map.of("disputeId", disputeId));
                if (!repository.updateIfVersion(doc, expectedVersion)) {
                    throw new IllegalStateException("会话已被并发修改，请重试");
                }
            } catch (Exception e) {
                recordItemRegenFailure(
                        sessionId, disputeId, runId, "ELAB_FAILED",
                        e.getMessage() == null ? "未知错误" : e.getMessage());
                log.error("单条争议阐述后台失败 sessionId={} disputeId={}", sessionId, disputeId, e);
            }
        });
    }

    private void recordItemRegenFailure(
            String sessionId, String disputeId, String runId, String code, String message) {
        CaseAnalysisSessionDocument current = requireSession(sessionId);
        int expectedVersion = current.getRowVersion() == null ? 0 : current.getRowVersion();
        CaseDisputeItem currentFocus = requireDisputeItem(current, disputeId);
        currentFocus.setDescriptionStatus(DISPUTE_DESC_FAILED);
        currentFocus.setDescriptionMessage(message);
        currentFocus.setActiveRunId(null);
        CaseAnalysisNodeRunSupport.fail(current, runId, code, message);
        if (!repository.updateIfVersion(current, expectedVersion)) {
            log.warn("记录争点regen失败状态时发生并发冲突 sessionId={} runId={}", sessionId, runId);
        }
    }

    private static CaseAnalysisSessionDocument detachedCopy(CaseAnalysisSessionDocument source) {
        return SNAPSHOT_MAPPER.convertValue(source, CaseAnalysisSessionDocument.class);
    }

    private static void applyElaboration(CaseDisputeItem target, CaseDisputeItem updated) {
        if (updated == null) {
            return;
        }
        if (StringUtils.hasText(updated.getElaboration())) {
            target.setElaboration(updated.getElaboration());
        }
        if (StringUtils.hasText(updated.getRetrievalQuery())) {
            target.setRetrievalQuery(updated.getRetrievalQuery());
        }
        if (StringUtils.hasText(updated.getDisputeType())) {
            target.setDisputeType(updated.getDisputeType());
        }
        if (StringUtils.hasText(updated.getFactBasis())) {
            target.setFactBasis(updated.getFactBasis());
        }
    }

    void assertItemRegenRunnable(CaseAnalysisSessionDocument doc) {
        if (doc == null) {
            return;
        }
        if (CaseAnalysisStatusEnum.RUNNING.getCode().equals(doc.getStatus())) {
            throw new IllegalStateException("当前会话正在分析中，请稍后再试");
        }
        if (doc.getDisputes() == null || doc.getDisputes().isEmpty()) {
            throw new IllegalArgumentException("请先完成争议焦点");
        }
        for (CaseDisputeItem item : doc.getDisputes()) {
            if (DISPUTE_DESC_GENERATING.equals(item.getDescriptionStatus())) {
                throw new IllegalStateException("已有争议焦点正在重新生成，请稍后再试");
            }
        }
    }

    private CaseDisputeItem requireDisputeItem(CaseAnalysisSessionDocument doc, String disputeId) {
        if (doc.getDisputes() == null) {
            throw new IllegalArgumentException("争议焦点不存在：" + disputeId);
        }
        for (CaseDisputeItem item : doc.getDisputes()) {
            if (disputeId.equals(item.getId())) {
                return item;
            }
        }
        throw new IllegalArgumentException("争议焦点不存在：" + disputeId);
    }

    private void validateCanonicalRegenReady(
            CaseAnalysisSessionDocument doc, CaseDisputeItem focus) {
        String revision = String.valueOf(doc.getIssueRevision() == null ? 0L : doc.getIssueRevision());
        if (!StringUtils.hasText(focus.getCanonicalIssueId())) {
            throw new IllegalStateException("P05_NOT_READY: dispute lacks canonicalIssueId");
        }
        boolean active = doc.getAnalysisIssues() != null && doc.getAnalysisIssues().stream().anyMatch(issue ->
                focus.getCanonicalIssueId().equals(issue.getIssueId())
                        && revision.equals(issue.getRevision())
                        && (issue.getStatus() == com.moonligh.caseanalysis.domain.caseanalysis.ledger.AnalysisIssue.Status.ACTIVE
                                || issue.getStatus() == com.moonligh.caseanalysis.domain.caseanalysis.ledger.AnalysisIssue.Status.USER_ADDED));
        boolean concluded = doc.getIssueConclusions() != null && doc.getIssueConclusions().stream().anyMatch(conclusion ->
                focus.getCanonicalIssueId().equals(conclusion.getIssueId())
                        && revision.equals(conclusion.getRevision()));
        if (!active || !concluded) {
            throw new IllegalStateException("P05_NOT_READY: dispute canonical backing is missing or stale");
        }
        if (canonicalIssueAnalysisService != null) {
            canonicalIssueAnalysisService.validateDisplayReady(doc);
        }
    }

    private void validateCanonicalReadinessIfPresent(CaseAnalysisSessionDocument doc) {
        if (canonicalIssueAnalysisService != null
                && doc != null
                && doc.getAnalysisIssues() != null
                && !doc.getAnalysisIssues().isEmpty()) {
            canonicalIssueAnalysisService.validateDisplayReady(doc);
        }
    }

    /** 委托 ResultComposite：检索 → fork/join 五成果 → 质检落库（同步） */
    private CaseAnalysisResults runResultComposite(String sessionId, Integer regenTabCode) {
        requireId(sessionId);
        CaseAnalysisSessionDocument doc = requireSession(sessionId);
        validateCanonicalReadinessIfPresent(doc);
        assertRunnable(doc);
        validateResultsPrerequisites(doc);
        prepareResultsRun(doc, regenTabCode);
        return runWithSessionScope(doc, () -> {
            repository.update(doc);
            return executeResultsComposite(doc, regenTabCode);
        });
    }

    private void prepareResultsRun(CaseAnalysisSessionDocument doc, Integer regenTabCode) {
        if (regenTabCode != null) {
            if (doc.getResults() == null) {
                throw new IllegalArgumentException("请先完成分析成果生成");
            }
            String tabKey = CaseAnalysisResultVersionSupport.metaKey(
                    CaseAnalysisResultTabEnum.getByCode(regenTabCode));
            CaseAnalysisResultVersionSupport.beginSingleTabPending(doc, tabKey);
        } else if (CaseAnalysisResultVersionSupport.hasPublishedResults(doc)) {
            CaseAnalysisNodeRunSupport.supersedeActive(doc, "RESULTS");
            CaseAnalysisResultVersionSupport.beginPending(doc);
        } else {
            CaseAnalysisResultVersionSupport.beginFirstRun(doc);
        }
    }

    /** 提交后台任务；调用线程立即返回 */
    private void submitResultsRunAsync(String sessionId, Integer regenTabCode, String nextStepActionId) {
        requireId(sessionId);
        CaseAnalysisSessionDocument doc = requireSession(sessionId);
        assertRunnable(doc);
        validateResultsPrerequisites(doc);
        prepareResultsRun(doc, regenTabCode);
        String jobId = StringUtils.hasText(nextStepActionId)
                ? nextStepActionId : UUID.randomUUID().toString();
        registerResultsJob(doc, jobId, regenTabCode);
        doc.setAsyncJobNextStepActionId(nextStepActionId);
        markRunning(doc);
        kickResultsJob(sessionId, jobId, regenTabCode, nextStepActionId);
        log.info("④法律意见已提交后台 sessionId={} regenTab={}", sessionId, regenTabCode);
    }

    private static void registerResultsJob(
            CaseAnalysisSessionDocument doc, String jobId, Integer tabCode) {
        PersistentResultsJobState.register(doc, jobId, tabCode, null);
    }

    private void kickResultsJob(
            String sessionId, String jobId, Integer tabCode, String nextStepActionId) {
        CaseAnalysisSessionDocument doc = requireSession(sessionId);
        if (!jobId.equals(doc.getAsyncJobId())) return;
        long now = System.currentTimeMillis();
        if (!PersistentResultsJobState.claim(
                doc, now, Duration.ofMinutes(2).toMillis())) return;
        int rowVersion = doc.getRowVersion() == null ? 0 : doc.getRowVersion();
        if (!repository.updateIfVersion(doc, rowVersion)) return;
        LlmUsageAttribution attr = LlmUsageAttribution.session(sessionId);
        try {
            Runnable task = LlmUsageScope.wrap(() -> {
                executeResultsRunAsync(
                        sessionId, tabCode, attr, resultsRunClaim(doc, nextStepActionId));
                completeResultsJob(sessionId, jobId);
            });
            if (executionTraceScope != null) {
                task = executionTraceScope.wrap(task);
            }
            task = TenantContext.wrap(task);
            stageAsyncExecutor.execute(task);
        } catch (RuntimeException rejected) {
            releaseResultsJob(sessionId, jobId, rejected.getMessage());
        }
    }

    private void releaseResultsJob(String sessionId, String jobId, String message) {
        CaseAnalysisSessionDocument current = requireSession(sessionId);
        if (!jobId.equals(current.getAsyncJobId()) || !"CLAIMED".equals(current.getAsyncJobStatus())) return;
        int version = current.getRowVersion() == null ? 0 : current.getRowVersion();
        PersistentResultsJobState.release(current, message);
        repository.updateIfVersion(current, version);
    }

    private void completeResultsJob(String sessionId, String jobId) {
        CaseAnalysisSessionDocument current = requireSession(sessionId);
        if (!jobId.equals(current.getAsyncJobId())) return;
        int version = current.getRowVersion() == null ? 0 : current.getRowVersion();
        PersistentResultsJobState.complete(
                current, CaseAnalysisStatusEnum.FAILED.getCode().equals(current.getStatus()));
        repository.updateIfVersion(current, version);
    }

    @org.springframework.scheduling.annotation.Scheduled(fixedDelay = 5000L)
    public void reconcileResultsJobs() {
        for (CaseAnalysisSessionDocument doc : repository.listRecoverableAsyncJobs(1000)) {
            if (doc == null || !"RESULTS".equals(doc.getAsyncJobType())) continue;
            long now = System.currentTimeMillis();
            if ("PENDING".equals(doc.getAsyncJobStatus())
                    || ("CLAIMED".equals(doc.getAsyncJobStatus())
                        && doc.getAsyncJobLeaseUntilMs() != null
                        && doc.getAsyncJobLeaseUntilMs() <= now)) {
                kickResultsJob(
                        doc.getSessionId(), doc.getAsyncJobId(), doc.getAsyncJobTab(),
                        doc.getAsyncJobNextStepActionId());
            }
        }
    }

    private void validateResultsPrerequisites(CaseAnalysisSessionDocument doc) {
        if (doc.getOrganize() == null || doc.getDisputes() == null || doc.getDisputes().isEmpty()) {
            throw new IllegalArgumentException("请先完成案情梳理与争议焦点并确认");
        }
        requireResultsReadiness(doc, qualityEnforcementProperties);
        // BLOCK：P05 质量未通过则不启动成果并行；P11 仍可由 repair/reAudit 入口单独触发
        QualitySloBridge.requireLatestNodeQuality(qualityEnforcementProperties, doc, "P05");
    }

    /** P03 未就绪时只允许 P04/P05 的补证型路径，禁止生成 P06–P10 实体成果。 */
    private static void requireDisputeReadiness(
            CaseAnalysisSessionDocument doc, QualityEnforcementProperties enforcement) {
        if (doc == null || doc.getOrganize() == null) {
            return;
        }
        if (!CaseAnalysisPrerequisitePolicy.p03Ready(doc, enforcement)) {
            throw new IllegalStateException("P03_NOT_READY: 服务端最近 P03 未准入争议焦点");
        }
    }

    private static void requireResultsReadiness(
            CaseAnalysisSessionDocument doc, QualityEnforcementProperties enforcement) {
        if (doc == null || doc.getOrganize() == null) {
            return;
        }
        if (!CaseAnalysisPrerequisitePolicy.p03Ready(doc, enforcement)) {
            throw new IllegalStateException("P03_NOT_READY: 服务端最近 P03 未准入法律意见");
        }
        if (!CaseAnalysisPrerequisitePolicy.p05Ready(doc, enforcement)) {
            throw new IllegalStateException("P05_NOT_READY: 服务端最近 P05/争点未就绪");
        }
    }

    private void executeResultsRunAsync(
            String sessionId,
            Integer regenTabCode,
            LlmUsageAttribution attr,
            String nextStepActionId) {
        LlmUsageScope.runWith(attr, () -> {
            CaseAnalysisSessionDocument doc = requireSession(sessionId);
            usageSummary.seedFromDb(sessionId);
            try {
                executeResultsComposite(doc, regenTabCode);
                nextStepService.completeAsyncAction(sessionId, nextStepActionId, true, null, null);
            } catch (Exception e) {
                String failMsg = CaseAnalysisResultComposite.safeExceptionMessage(e);
                markFailed(requireSession(sessionId), failMsg);
                nextStepService.completeAsyncAction(
                        sessionId, nextStepActionId, false, "P11_BLOCKED", failMsg);
                log.error("④法律意见后台失败 sessionId={}", sessionId, e);
            }
        });
    }

    static String resultsRunClaim(CaseAnalysisSessionDocument doc, String requestedActionId) {
        return requestedActionId;
    }

    private CaseAnalysisResults executeResultsComposite(CaseAnalysisSessionDocument doc, Integer regenTabCode) {
        try {
            CaseAnalysisInvocationLog.stageWithSession(
                    doc.getSessionId(),
                    "④法律意见",
                    "API开始",
                    regenTabCode == null ? "全量生成" : "重跑Tab=" + regenTabCode);
            CaseAnalysisContext ctx = newContext(doc);
            ctx.setRegenTabCode(regenTabCode);
            AnalysisRunBudget budget = ctx.getAnalysisRunBudget();
            QualitySloBridge.applyTimeoutIfNeeded(doc, budget);
            resultComposite.run(ctx);
            reportPublishedResults(doc, regenTabCode);
            return doc.getResults();
        } catch (Exception e) {
            markFailed(doc, CaseAnalysisResultComposite.safeExceptionMessage(e));
            throw new IllegalStateException(
                    "成果生成失败：" + CaseAnalysisResultComposite.safeExceptionMessage(e), e);
        }
    }

    /**
     * 仅在 P11 质检、版本晋升都完成后调用。全量生成评五个 Tab；单 Tab 重跑只评改动项，
     * 两种场景都会补一条整包发布终评，便于比较版本回归。
     */
    private void reportPublishedResults(CaseAnalysisSessionDocument doc, Integer regenTabCode) {
        if (doc.getResults() == null) {
            return;
        }
        Map<String, Object> input = evalPayload(
                "trigger", regenTabCode == null ? "RESULTS_PACKAGE_PUBLISHED" : "RESULT_TAB_REPUBLISHED",
                "organize", doc.getOrganize(),
                "disputes", doc.getDisputes());
        if (regenTabCode == null || regenTabCode == CaseAnalysisResultTabEnum.JUDGMENT.getCode()) {
            reportResultTab(doc, CaseAnalysisEvalCheckpointEnum.RESULT_JUDGMENT, input, doc.getResults().getJudgment());
        }
        if (regenTabCode == null || regenTabCode == CaseAnalysisResultTabEnum.LAW.getCode()) {
            reportResultTab(doc, CaseAnalysisEvalCheckpointEnum.RESULT_LAW, input, doc.getResults().getLawApply());
        }
        if (regenTabCode == null || regenTabCode == CaseAnalysisResultTabEnum.OPINION.getCode()) {
            reportResultTab(doc, CaseAnalysisEvalCheckpointEnum.RESULT_OPINION, input, doc.getResults().getOpinion());
        }
        if (regenTabCode == null || regenTabCode == CaseAnalysisResultTabEnum.EVIDENCE.getCode()) {
            reportResultTab(doc, CaseAnalysisEvalCheckpointEnum.RESULT_EVIDENCE, input, doc.getResults().getEvidence());
        }
        if (regenTabCode == null || regenTabCode == CaseAnalysisResultTabEnum.EXTEND.getCode()) {
            reportResultTab(doc, CaseAnalysisEvalCheckpointEnum.RESULT_EXTEND, input, doc.getResults().getExtend());
        }
        Map<String, Object> output = new LinkedHashMap<>();
        output.put("results", doc.getResults());
        output.put("guard", doc.getGuard());
        output.put("resultVersion", doc.getResultVersion());
        evalReporter.reportAsync(doc.getSessionId(), CaseAnalysisEvalCheckpointEnum.RESULTS, input, output, null);
    }

    private void reportResultTab(
            CaseAnalysisSessionDocument doc,
            CaseAnalysisEvalCheckpointEnum checkpoint,
            Map<String, Object> input,
            Object tabOutput) {
        evalReporter.reportAsync(doc.getSessionId(), checkpoint, input, tabOutput, null);
    }

    /** Map.of 不接受 null；评测是旁路能力，构造评测载荷绝不能因可选字段中断主流程。 */
    private static Map<String, Object> evalPayload(Object... pairs) {
        Map<String, Object> payload = new LinkedHashMap<>();
        for (int i = 0; pairs != null && i + 1 < pairs.length; i += 2) {
            payload.put(String.valueOf(pairs[i]), pairs[i + 1]);
        }
        return payload;
    }

    private <T> T runWithSessionScope(CaseAnalysisSessionDocument doc, java.util.function.Supplier<T> body) {
        usageSummary.seedFromDb(doc.getSessionId());
        markRunning(doc);
        return LlmUsageScope.runWith(LlmUsageAttribution.session(doc.getSessionId()), body);
    }

    private CaseAnalysisContext newContext(CaseAnalysisSessionDocument doc) {
        CaseAnalysisContext ctx = new CaseAnalysisContext();
        ctx.setSessionId(doc.getSessionId());
        ctx.setDoc(doc);
        AnalysisRunBudget budget = QualitySloBridge.resolveBudget(budgetFactory, doc);
        ctx.setAnalysisRunBudget(budget);
        return ctx;
    }

    public void assertRunnable(CaseAnalysisSessionDocument doc) {
        if (doc == null || doc.getStatus() == null) {
            return;
        }
        repairJobService.reconcileStaleJobs(doc, Duration.ofMinutes(20));
        if (CaseAnalysisRepairJobService.EXEC_REPAIRING.equals(doc.getExecutionStatus())
                || repairJobService.findActive(doc) != null) {
            throw new IllegalStateException("当前会话正在定向修复中，请稍后再试");
        }
        if (!CaseAnalysisStatusEnum.RUNNING.getCode().equals(doc.getStatus())) {
            return;
        }
        CaseAnalysisNodeRunSupport.reconcileStaleRuns(doc, Duration.ofMinutes(20));
        if (!CaseAnalysisNodeRunSupport.activeRuns(doc).isEmpty()) {
            throw new IllegalStateException("当前会话正在分析中，请稍后再试");
        }
        doc.setStatus(CaseAnalysisStatusEnum.READY.getCode());
        doc.setErrorMessage(null);
        repository.update(doc);
    }

    /**
     * 普通请求仍受 repairing 锁保护；只有当前 RUNNING repair job 走受限入口时，
     * 才允许其重建自己的同步/梳理/争点快照。这样避免 worker 被自身锁死。
     */
    private void assertRunnableForRepair(CaseAnalysisSessionDocument doc, String repairJobId) {
        if (!StringUtils.hasText(repairJobId)) {
            assertRunnable(doc);
            return;
        }
        repairJobService.reconcileStaleJobs(doc, Duration.ofMinutes(20));
        var active = repairJobService.findActive(doc);
        if (active == null || !repairJobId.equals(active.getJobId())
                || !repairJobId.equals(doc.getActiveRepairJobId())) {
            throw new IllegalStateException("repair job 不拥有当前会话：" + repairJobId);
        }
        // P11 repair 已在 parent run 中记录；这里仅清理已经失效的普通节点运行记录。
        CaseAnalysisNodeRunSupport.reconcileStaleRuns(doc, Duration.ofMinutes(20));
    }

    void clearDownstream(CaseAnalysisSessionDocument doc, CaseAnalysisStepEnum fromStep) {
        support.clearDownstream(doc, fromStep);
    }

    private void markRunning(CaseAnalysisSessionDocument doc) {
        setRunning(doc);
        repository.update(doc);
    }

    private static void setRunning(CaseAnalysisSessionDocument doc) {
        doc.setStatus(CaseAnalysisStatusEnum.RUNNING.getCode());
        doc.setErrorMessage(null);
    }

    /** 未完成④法律意见时不把会话记成失败，历史打开仍是可继续的工作台。 */
    private void restoreReady(CaseAnalysisSessionDocument doc) {
        doc.setStatus(CaseAnalysisStatusEnum.READY.getCode());
        doc.setErrorMessage(null);
        repository.update(doc);
    }

    private List<AttachmentUploadRes> hydrateAttachments(List<String> attachmentIds) {
        List<AttachmentUploadRes> out = new ArrayList<>();
        if (attachmentIds == null || attachmentIds.isEmpty() || attachmentService == null) {
            return out;
        }
        for (String raw : attachmentIds) {
            if (!StringUtils.hasText(raw)) {
                continue;
            }
            try {
                out.add(attachmentService.organizeStatus(raw.trim()));
                if (materialSyncPackResolver != null) {
                    log.debug("hydrate attachment via organizeStatus; P02 material SPI is {}",
                            materialSyncPackResolver.getClass().getSimpleName());
                }
            } catch (RuntimeException e) {
                log.warn("历史恢复附件失败 attachmentId={}: {}", raw, e.getMessage());
            }
        }
        return out;
    }

    private void markFailed(CaseAnalysisSessionDocument doc, String message) {
        doc.setStatus(CaseAnalysisStatusEnum.FAILED.getCode());
        doc.setErrorMessage(message == null ? "未知错误" : message);
        repository.update(doc);
    }

    private void requireId(String sessionId) {
        if (!StringUtils.hasText(sessionId)) {
            throw new IllegalArgumentException("会话不能为空");
        }
    }

    private CaseAnalysisSessionDocument requireSession(String sessionId) {
        Optional<CaseAnalysisSessionDocument> opt = repository.findById(sessionId);
        if (opt.isEmpty()) {
            throw new IllegalArgumentException("会话不存在：sessionId=" + sessionId);
        }
        return opt.get();
    }

    private SessionListItem toListItem(CaseAnalysisSessionDocument doc) {
        SessionListItem item = new SessionListItem();
        item.setSessionId(doc.getSessionId());
        item.setTitle(doc.getTitle());
        item.setModule("CASE_ANALYSIS");
        if (doc.getOrganize() != null) {
            item.setCauseOfAction(doc.getOrganize().getCauseOfAction());
            if (doc.getOrganize().getPlaintiffs() != null && !doc.getOrganize().getPlaintiffs().isEmpty()) {
                item.setParty(String.join("、", doc.getOrganize().getPlaintiffs()));
            }
        }
        item.setStep(doc.getStep());
        item.setStatus(doc.getStatus());
        item.setCreatedAt(doc.getCreatedAt());
        item.setUpdatedAt(doc.getUpdatedAt());
        return item;
    }

    private SessionDetailRes toDetail(CaseAnalysisSessionDocument doc) {
        SessionDetailRes res = new SessionDetailRes();
        res.setSessionId(doc.getSessionId());
        res.setTitle(doc.getTitle());
        res.setTenantId(doc.getTenantId());
        res.setMatterId(doc.getMatterId());
        res.setFactCoverageReport(doc.getFactCoverageReport());
        res.setClaimSupportContracts(doc.getClaimSupportContracts() == null
                ? new ArrayList<>()
                : new ArrayList<>(doc.getClaimSupportContracts()));
        res.setStep(doc.getStep());
        res.setStatus(doc.getStatus());
        res.setSync(doc.getSync());
        res.setAttachments(hydrateAttachments(doc.getAttachmentIds()));
        res.setOrganize(doc.getOrganize());
        res.setKnowledgeGraph(doc.getKnowledgeGraph());
        res.setDisputes(doc.getDisputes() == null ? new ArrayList<>() : new ArrayList<>(doc.getDisputes()));
        res.setResults(doc.getResults());
        res.setGuard(doc.getGuard());
        res.setResultVersion(doc.getResultVersion());
        res.setPendingResultVersion(doc.getPendingResultVersion());
        res.setResultsMeta(doc.getResultsMeta() == null ? new LinkedHashMap<>() : new LinkedHashMap<>(doc.getResultsMeta()));
        res.setPreviousResults(doc.getPreviousResults());
        res.setPendingResults(doc.getPendingResults());
        res.setPendingResultsMeta(doc.getPendingResultsMeta() == null
                ? new LinkedHashMap<>()
                : new LinkedHashMap<>(doc.getPendingResultsMeta()));
        res.setNodeRuns(doc.getNodeRuns() == null ? new ArrayList<>() : new ArrayList<>(doc.getNodeRuns()));
        res.setActiveRuns(CaseAnalysisNodeRunSupport.activeRuns(doc));
        res.setResultsPromoteMessage(doc.getResultsPromoteMessage());
        res.setErrorMessage(doc.getErrorMessage());
        res.setUpstreamRepairStatus(doc.getUpstreamRepairStatus());
        res.setExecutionStatus(doc.getExecutionStatus());
        res.setNextStepActionId(doc.getNextStepActionId());
        res.setNextStepAction(doc.getNextStepAction() == null ? null : doc.getNextStepAction().name());
        res.setNextStepActionStatus(doc.getNextStepActionStatus());
        res.setNextStepRunId(doc.getNextStepRunId());
        res.setWriteActionId(doc.getWriteActionId());
        res.setWriteActionType(doc.getWriteActionType());
        res.setWriteActionRevisionLayer(doc.getWriteActionRevisionLayer());
        res.setWriteActionExpectedRevision(doc.getWriteActionExpectedRevision());
        res.setWriteActionStatus(doc.getWriteActionStatus());
        res.setWriteActionError(doc.getWriteActionError());
        res.setAsyncJobId(doc.getAsyncJobId());
        res.setAsyncJobType(doc.getAsyncJobType());
        res.setAsyncJobStatus(doc.getAsyncJobStatus());
        res.setAsyncJobLastError(doc.getAsyncJobLastError());
        res.setBusinessStatus(CaseAnalysisRepairJobService.businessStatus(doc));
        res.setActiveRepairJob(repairJobService.findActive(doc));
        res.setRepairJobs(doc.getRepairJobs() == null ? new ArrayList<>() : new ArrayList<>(doc.getRepairJobs()));
        res.setCreatedAt(doc.getCreatedAt());
        res.setUpdatedAt(doc.getUpdatedAt());
        res.setOrganizeRev(doc.getOrganizeRev());
        res.setDisputeRev(doc.getDisputeRev());
        res.setInputRevision(doc.getInputRevision() == null ? 0L : doc.getInputRevision());
        res.setFactRevision(doc.getFactRevision() == null ? 0L : doc.getFactRevision());
        res.setIssueRevision(doc.getIssueRevision() == null ? 0L : doc.getIssueRevision());
        res.setAnalysisIssues(doc.getAnalysisIssues() == null ? new ArrayList<>() : new ArrayList<>(doc.getAnalysisIssues()));
        res.setResearchQuestions(doc.getResearchQuestions() == null
                ? new ArrayList<>() : new ArrayList<>(doc.getResearchQuestions()));
        res.setAuthorityRefs(doc.getAuthorityRefs() == null ? new ArrayList<>() : new ArrayList<>(doc.getAuthorityRefs()));
        res.setIssueConclusions(doc.getIssueConclusions() == null
                ? new ArrayList<>() : new ArrayList<>(doc.getIssueConclusions()));
        res.setCanonicalWarnings(doc.getCanonicalWarnings() == null
                ? new ArrayList<>() : new ArrayList<>(doc.getCanonicalWarnings()));
        String canonicalWarning = canonicalReadWarning(doc);
        if (canonicalWarning != null && !res.getCanonicalWarnings().contains(canonicalWarning)) {
            res.getCanonicalWarnings().add(canonicalWarning);
        }
        Map<String, Object> canonicalSummary = new LinkedHashMap<>();
        canonicalSummary.put("issues", res.getAnalysisIssues().size());
        canonicalSummary.put("activeIssues", res.getAnalysisIssues().stream().filter(issue ->
                issue.getStatus() == com.moonligh.caseanalysis.domain.caseanalysis.ledger.AnalysisIssue.Status.ACTIVE
                        || issue.getStatus() == com.moonligh.caseanalysis.domain.caseanalysis.ledger.AnalysisIssue.Status.USER_ADDED).count());
        canonicalSummary.put("researchQuestions", res.getResearchQuestions().size());
        canonicalSummary.put("verifiedAuthorities", res.getAuthorityRefs().stream().filter(ref ->
                ref.getValidationStatus() == com.moonligh.caseanalysis.domain.caseanalysis.ledger.AuthorityRef.ValidationStatus.VERIFIED).count());
        canonicalSummary.put("conclusions", res.getIssueConclusions().size());
        res.setCanonicalSummary(canonicalSummary);
        res.setResultsOrganizeRev(doc.getResultsOrganizeRev());
        res.setResultsDisputeRev(doc.getResultsDisputeRev());
        res.setRetrievalRunId(doc.getRetrievalRunId());
        res.setRetrievalPlans(doc.getRetrievalPlans() == null ? new ArrayList<>() : new ArrayList<>(doc.getRetrievalPlans()));
        res.setRetrievalClosures(doc.getRetrievalClosures() == null ? new ArrayList<>() : new ArrayList<>(doc.getRetrievalClosures()));
        res.setStatuteResolutionTasks(doc.getStatuteResolutionTasks() == null ? new ArrayList<>() : new ArrayList<>(doc.getStatuteResolutionTasks()));
        res.setRecoveryRecords(doc.getRecoveryRecords() == null ? new ArrayList<>() : new ArrayList<>(doc.getRecoveryRecords()));
        res.setMcpInvocationRecords(doc.getMcpInvocationRecords() == null ? new ArrayList<>() : new ArrayList<>(doc.getMcpInvocationRecords()));
        res.setRetrievalTrace(RetrievalTraceAssembler.assemble(doc));
        res.setEvidenceSnapshot(doc.getEvidenceSnapshot());
        res.setClaimLedger(doc.getClaimLedger() == null ? new ArrayList<>() : new ArrayList<>(doc.getClaimLedger()));
        res.setClaimLedgerSummary(claimLedgerSummaryBuilder.build(doc));
        res.setPartyResolutions(doc.getPartyResolutions() == null ? new ArrayList<>() : new ArrayList<>(doc.getPartyResolutions()));
        res.setFactLedger(doc.getFactLedger() == null ? new ArrayList<>() : new ArrayList<>(doc.getFactLedger()));
        res.setExportOutbox(doc.getExportOutbox() == null ? new ArrayList<>() : new ArrayList<>(doc.getExportOutbox()));
        res.setNodeRunMetrics(NodeRunMetricsAggregator.summarize(doc.getNodeRuns()));
        res.setStatuteHitCount(doc.getStatuteHits() == null ? 0 : doc.getStatuteHits().size());
        res.setCaseHitCount(doc.getCaseHits() == null ? 0 : doc.getCaseHits().size());
        res.setResultsStale(support.resultsStale(doc));
        if (doc.getLegalResearchSnapshot() != null) {
            res.setLegalResearchSnapshotId(doc.getLegalResearchSnapshot().snapshotId());
            boolean special = doc.getLegalResearchSnapshot().researchGaps() != null
                    && doc.getLegalResearchSnapshot().researchGaps().stream()
                    .anyMatch(g -> g != null && g.specialResearchRequired());
            res.setSpecialResearchRequired(special);
        } else {
            res.setSpecialResearchRequired(false);
        }
        if (doc.getSpecialResearchMeta() != null
                && doc.getSpecialResearchMeta().get("specialResearchTaskId") != null) {
            res.setSpecialResearchTaskId(String.valueOf(doc.getSpecialResearchMeta().get("specialResearchTaskId")));
        }
        res.setQualityStatus(com.moonligh.caseanalysis.service.caseanalysis.quality.QualityStatusProjector.fromGuard(doc.getGuard()));
        res.setTiming(com.moonligh.caseanalysis.service.caseanalysis.quality.QualityStatusProjector.timingFromNodeRuns(
                doc.getNodeRuns()));
        res.setNodeDetails(com.moonligh.caseanalysis.service.caseanalysis.quality.QualityStatusProjector.projectNodeDetails(
                doc.getNodeRuns()));
        res.setPublishable(canonicalWarning == null && Boolean.TRUE.equals(doc.getPublishable()));
        res.setBlockedCode(canonicalWarning == null ? doc.getBlockedCode() : "STALE_RESULT");
        res.setBlockedNode(doc.getBlockedNode());
        res.setTerminalStatus(doc.getTerminalStatus());
        res.setPipelineMode(doc.getPipelineMode() != null
                ? doc.getPipelineMode()
                : (doc.getOrganize() == null ? null : doc.getOrganize().getPipelineMode()));
        res.setAdmission(doc.getAdmissionDecision() != null
                ? doc.getAdmissionDecision()
                : (doc.getOrganize() == null ? null : doc.getOrganize().getAdmissionDecision()));
        res.setManualTaskIds(doc.getManualTaskIds() == null ? new ArrayList<>() : new ArrayList<>(doc.getManualTaskIds()));
        res.setPartyIdentityTasks(
                doc.getPartyIdentityTasks() == null ? new ArrayList<>() : new ArrayList<>(doc.getPartyIdentityTasks()));
        res.setEvidenceSupplementTasks(
                doc.getEvidenceSupplementTasks() == null
                        ? new ArrayList<>()
                        : new ArrayList<>(doc.getEvidenceSupplementTasks()));
        if (doc.getRuntimeVersion() != null && !doc.getRuntimeVersion().isEmpty()) {
            res.setRuntimeVersion(new LinkedHashMap<>(doc.getRuntimeVersion()));
        } else if (runtimeVersion != null) {
            res.setRuntimeVersion(new LinkedHashMap<>(runtimeVersion.snapshot()));
        }
        boolean mayRun = false;
        var admission = res.getAdmission();
        if (admission != null) {
            mayRun = admission.isCanRunFullPipeline()
                    && !"MANUAL_VERIFY_REQUIRED".equals(doc.getTerminalStatus())
                    && !"EVIDENCE_REQUIRED".equals(doc.getTerminalStatus())
                    && !"QUALITY_REPAIR_REQUIRED".equals(doc.getTerminalStatus());
        } else {
            mayRun = doc.getOrganize() != null
                    && Boolean.TRUE.equals(doc.getOrganize().getCanRunDownstream())
                    && !"MANUAL_VERIFY_REQUIRED".equals(doc.getTerminalStatus())
                    && !"EVIDENCE_REQUIRED".equals(doc.getTerminalStatus())
                    && !"QUALITY_REPAIR_REQUIRED".equals(doc.getTerminalStatus());
        }
        res.setMayRunDownstream(mayRun);
        if (mayRun) {
            res.setNextAction("CONTINUE_ANALYSIS");
            res.setRetryEndpoint(null);
        } else if (StringUtils.hasText(doc.getTerminalStatus())) {
            res.setNextAction("COMPLETE_MANUAL_TASKS");
            res.setRetryEndpoint("完成任务后重新同步并运行P03");
        } else {
            res.setNextAction(null);
            res.setRetryEndpoint(null);
        }
        applyP02FactView(doc, res);
        return res;
    }

    private void applyP02FactView(CaseAnalysisSessionDocument doc, SessionDetailRes res) {
        var pack = doc.getStandaloneInputPack();
        if (pack != null) {
            res.setP02Readiness(pack.p02Readiness() == null || pack.p02Readiness().isBlank()
                    ? "NOT_CREATED" : pack.p02Readiness());
            res.setMaterialFacts(pack.materialFacts() == null
                    ? new ArrayList<>() : new ArrayList<>(pack.materialFacts()));
            res.setMaterialConflicts(pack.conflicts() == null
                    ? new ArrayList<>() : new ArrayList<>(pack.conflicts()));
            res.setMissingThemes(pack.missingThemes() == null
                    ? new ArrayList<>() : new ArrayList<>(pack.missingThemes()));
            res.setP02Warnings(pack.warnings() == null
                    ? new ArrayList<>() : new ArrayList<>(pack.warnings()));
            return;
        }
        com.moonligh.caseanalysis.material.CaseMaterialFactSet set = materialFactQuery == null
                || !StringUtils.hasText(doc.getSessionId())
                ? null
                : materialFactQuery.findLatestCaseFactSet(doc.getSessionId());
        if (set == null) {
            res.setP02Readiness("NOT_CREATED");
            res.setMaterialFacts(new ArrayList<>());
            res.setMaterialConflicts(new ArrayList<>());
            res.setMissingThemes(new ArrayList<>());
            res.setP02Warnings(new ArrayList<>());
            return;
        }
        res.setP02Readiness(set.readiness() == null || set.readiness().isBlank()
                ? "NOT_CREATED" : set.readiness());
        res.setMaterialFacts(set.facts() == null ? new ArrayList<>() : new ArrayList<>(set.facts()));
        res.setMaterialConflicts(set.conflicts() == null
                ? new ArrayList<>() : new ArrayList<>(set.conflicts()));
        res.setMissingThemes(set.missingThemes() == null
                ? new ArrayList<>() : new ArrayList<>(set.missingThemes()));
        res.setP02Warnings(set.warnings() == null ? new ArrayList<>() : new ArrayList<>(set.warnings()));
    }

    private String canonicalReadWarning(CaseAnalysisSessionDocument doc) {
        if (canonicalIssueAnalysisService == null
                || doc == null
                || doc.getAnalysisIssues() == null
                || doc.getAnalysisIssues().isEmpty()) {
            return null;
        }
        try {
            canonicalIssueAnalysisService.validateCurrentRevision(doc);
            canonicalIssueAnalysisService.validateDisplayReady(doc);
            return null;
        } catch (RuntimeException error) {
            return "STALE_RESULT: canonical P04/P05 revision mismatch; run canonical repair before STEP3";
        }
    }
}
