package com.moonligh.caseanalysis.service.caseanalysis.pipeline;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.moonligh.caseanalysis.analysis.execution.ExecutionSpanCatalog;
import com.moonligh.caseanalysis.analysis.execution.ExecutionTraceScope;
import com.moonligh.caseanalysis.common.core.context.TenantContext;
import com.moonligh.caseanalysis.domain.caseanalysis.enums.CaseAnalysisResultTabEnum;
import com.moonligh.caseanalysis.domain.caseanalysis.enums.CaseAnalysisStatusEnum;
import com.moonligh.caseanalysis.domain.caseanalysis.enums.CaseAnalysisStepEnum;
import com.moonligh.caseanalysis.domain.caseanalysis.model.CaseAnalysisResults;
import com.moonligh.caseanalysis.domain.caseanalysis.model.CaseGuardIssue;
import com.moonligh.caseanalysis.domain.caseanalysis.model.CaseGuardResult;
import com.moonligh.caseanalysis.domain.caseanalysis.model.ResultTabMeta;
import com.moonligh.caseanalysis.domain.caseanalysis.model.SourceRef;
import com.moonligh.caseanalysis.domain.document.res.DocumentPanelItem;
import com.moonligh.caseanalysis.infra.caseanalysis.CaseAnalysisClosureProperties;
import com.moonligh.caseanalysis.infra.caseanalysis.CaseAnalysisSessionDocument;
import com.moonligh.caseanalysis.infra.caseanalysis.CaseAnalysisSessionRepository;
import com.moonligh.caseanalysis.infra.caprompt.CaseAnalysisPromptCatalog;
import com.moonligh.caseanalysis.infra.llmusage.CaseAnalysisSessionUsageSummary;
import com.moonligh.caseanalysis.infra.llmusage.LlmUsageScope;
import com.moonligh.caseanalysis.infra.pkulaw.PkuLawProperties;
import com.moonligh.caseanalysis.infra.rag.DualPathLegalRagService;
import com.moonligh.caseanalysis.service.caseanalysis.CaseAnalysisCitationGate;
import com.moonligh.caseanalysis.service.caseanalysis.CaseAnalysisNodeRunSupport;
import com.moonligh.caseanalysis.service.caseanalysis.CaseAnalysisResultVersionSupport;
import com.moonligh.caseanalysis.service.caseanalysis.CaseAnalysisResultVersionSupport.PromoteDecision;
import com.moonligh.caseanalysis.service.caseanalysis.CaseAnalysisSupport;
import com.moonligh.caseanalysis.service.caseanalysis.DualWriteNodeRunFacade;
import com.moonligh.caseanalysis.service.caseanalysis.DualWriteResultVersionFacade;
import com.moonligh.caseanalysis.service.caseanalysis.agent.QualityGuardAgent;
import com.moonligh.caseanalysis.service.caseanalysis.contract.CaseAnalysisLlmJsonGate;
import com.moonligh.caseanalysis.service.caseanalysis.logging.CaseAnalysisInvocationLog;
import com.moonligh.caseanalysis.service.caseanalysis.pipeline.result.ResultTabHandler;
import com.moonligh.caseanalysis.service.caseanalysis.quality.DeterministicQualityAudit;
import com.moonligh.caseanalysis.service.caseanalysis.quality.DisclaimerAndWordingGate;
import com.moonligh.caseanalysis.service.caseanalysis.quality.EvidenceAttachmentGate;
import com.moonligh.caseanalysis.service.caseanalysis.quality.EvidenceCountNormalizer;
import com.moonligh.caseanalysis.service.caseanalysis.quality.EvidenceBlockCanonicalizer;
import com.moonligh.caseanalysis.service.caseanalysis.quality.GuardIssueNormalizer;
import com.moonligh.caseanalysis.service.caseanalysis.quality.GuardResultMerger;
import com.moonligh.caseanalysis.service.caseanalysis.quality.LockedFactsConsistencyGate;
import com.moonligh.caseanalysis.service.caseanalysis.quality.P11UpstreamRepairPolicy;
import com.moonligh.caseanalysis.service.caseanalysis.quality.P11UpstreamRepairWorker;
import com.moonligh.caseanalysis.service.caseanalysis.quality.P11SafetyGate;
import com.moonligh.caseanalysis.service.caseanalysis.quality.P11AdvisoryReview;
import com.moonligh.caseanalysis.service.caseanalysis.quality.P11SafetyProperties;
import com.moonligh.caseanalysis.service.caseanalysis.quality.LockedFactsView;
import com.moonligh.caseanalysis.service.caseanalysis.quality.LawApplyHitFilter;
import com.moonligh.caseanalysis.service.caseanalysis.retrieval.JudgmentSampleRetrievalService;
import com.moonligh.caseanalysis.service.caseanalysis.retrieval.SessionRetrievalReuse;
import com.moonligh.caseanalysis.service.caseanalysis.context.CaseContextCompiler;
import com.moonligh.caseanalysis.service.caseanalysis.quality.AttachmentCoverageGate;
import com.moonligh.caseanalysis.service.caseanalysis.quality.CaseAnalysisRepairJobService;
import com.moonligh.caseanalysis.service.caseanalysis.quality.CitationExactHitGate;
import com.moonligh.caseanalysis.service.caseanalysis.quality.MinimumDeliverableGate;
import com.moonligh.caseanalysis.service.caseanalysis.quality.ResultStructureCanonicalizer;
import com.moonligh.caseanalysis.service.caseanalysis.quality.PartyNameConsistencyGate;
import com.moonligh.caseanalysis.service.caseanalysis.quality.P11GuardAttempt;
import com.moonligh.caseanalysis.service.caseanalysis.quality.P11GuardStatus;
import com.moonligh.caseanalysis.service.caseanalysis.quality.P11TransportFailure;
import com.moonligh.caseanalysis.service.caseanalysis.quality.p11.P11IssueDeduplicator;
import com.moonligh.caseanalysis.service.caseanalysis.quality.PaymentPhaseLedger;
import com.moonligh.caseanalysis.service.caseanalysis.quality.PaymentPlanConsistencyGate;
import com.moonligh.caseanalysis.service.caseanalysis.quality.RepairPlanner;
import com.moonligh.caseanalysis.service.caseanalysis.quality.RepairTargetResolver;
import com.moonligh.caseanalysis.service.caseanalysis.quality.LegacySessionSupport;
import com.moonligh.caseanalysis.service.caseanalysis.quality.RetrievalHitIdAssigner;
import com.moonligh.caseanalysis.service.caseanalysis.quality.SourceIdBackfiller;
import com.moonligh.caseanalysis.service.caseanalysis.projection.IssueConclusionProjectionContext;
import com.moonligh.caseanalysis.service.caseanalysis.quality.ResultEvidenceBinder;
import com.moonligh.caseanalysis.service.caseanalysis.quality.ToolEvidenceConsistencyGate;
import com.moonligh.caseanalysis.service.caseanalysis.evidence.EvidenceRequest;
import com.moonligh.caseanalysis.service.caseanalysis.evidence.EvidenceResolverRegistry;
import com.moonligh.caseanalysis.material.MaterialFactQuery;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.stream.Collectors;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

/**
 * 成果复合体：对齐流程图「统一检索 → fork 五结果并行 → join → 质检」。
 * <p>单 Tab 重跑时只执行对应分支，仍走质检收口。
 */
@Component
public class CaseAnalysisResultComposite {
    private final ThreadLocal<Boolean> coordinatedWrite = ThreadLocal.withInitial(() -> false);

    private final DualPathLegalRagService dualPathLegalRagService;
    private final CaseAnalysisCitationGate citationGate;
    private final CaseAnalysisSupport support;
    private final List<ResultTabHandler> resultTabHandlers;
    private final QualityGuardAgent qualityGuardAgent;
    private final ObjectMapper objectMapper;
    private final CaseAnalysisSessionRepository repository;
    private final CaseAnalysisPromptCatalog promptCatalog;
    private final GuardResultMerger guardResultMerger;
    private final EvidenceAttachmentGate evidenceAttachmentGate;
    private final EvidenceBlockCanonicalizer evidenceBlockCanonicalizer;
    private final DisclaimerAndWordingGate disclaimerAndWordingGate;
    private final GuardIssueNormalizer guardIssueNormalizer;
    private final LockedFactsConsistencyGate lockedFactsConsistencyGate;
    private final JudgmentSampleRetrievalService judgmentSampleRetrievalService;
    private final ExecutorService resultTabExecutor;
    private final CaseAnalysisSessionUsageSummary usageSummary;
    private final CaseAnalysisLlmJsonGate jsonGate;
    private final P11UpstreamRepairPolicy upstreamRepairPolicy;
    private final P11UpstreamRepairWorker upstreamRepairWorker;
    private final CaseContextCompiler contextCompiler;
    private final ToolEvidenceConsistencyGate toolEvidenceConsistencyGate;
    private final EvidenceResolverRegistry evidenceResolverRegistry;
    private final MaterialFactQuery materialFactQuery;
    private final CitationExactHitGate citationExactHitGate;
    private final MinimumDeliverableGate minimumDeliverableGate;
    private final ResultStructureCanonicalizer resultStructureCanonicalizer;
    private final PartyNameConsistencyGate partyNameConsistencyGate;
    private final AttachmentCoverageGate attachmentCoverageGate;
    private final SourceIdBackfiller sourceIdBackfiller;
    private final CaseAnalysisClosureProperties closureProperties;
    private final DualWriteNodeRunFacade dualWriteNodeRunFacade;
    private final DualWriteResultVersionFacade dualWriteResultVersionFacade;
    private final PkuLawProperties pkuLawProperties;
    private final PaymentPlanConsistencyGate paymentPlanConsistencyGate;
    @org.springframework.beans.factory.annotation.Autowired(required = false)
    private com.moonligh.caseanalysis.service.caseanalysis.retrieval.RecoveryRecorder recoveryRecorder;
    @org.springframework.beans.factory.annotation.Autowired(required = false)
    private com.moonligh.caseanalysis.service.caseanalysis.quality.CaseLedgerProjector caseLedgerProjector;
    @org.springframework.beans.factory.annotation.Autowired(required = false)
    private com.moonligh.caseanalysis.service.caseanalysis.quality.EvidenceSnapshotProjector evidenceSnapshotProjector =
            new com.moonligh.caseanalysis.service.caseanalysis.quality.EvidenceSnapshotProjector();
    @org.springframework.beans.factory.annotation.Autowired(required = false)
    private P11SafetyGate p11SafetyGate;
    @org.springframework.beans.factory.annotation.Autowired(required = false)
    private P11AdvisoryReview p11AdvisoryReview;
    @org.springframework.beans.factory.annotation.Autowired(required = false)
    private P11SafetyProperties p11SafetyProperties;
    @org.springframework.beans.factory.annotation.Autowired(required = false)
    private ExecutionTraceScope executionTraceScope;
    @org.springframework.beans.factory.annotation.Autowired(required = false)
    private com.moonligh.caseanalysis.service.caseanalysis.slo.CaseAnalysisSloProperties sloProperties;
    @org.springframework.beans.factory.annotation.Autowired(required = false)
    private com.moonligh.caseanalysis.service.caseanalysis.retrieval.StatuteResolutionTaskRunner statuteResolutionTaskRunner;
    @org.springframework.beans.factory.annotation.Autowired(required = false)
    private com.moonligh.caseanalysis.service.caseanalysis.quality.NodeQualityEvaluationService nodeQualityEvaluationService;
    @org.springframework.beans.factory.annotation.Autowired(required = false)
    private com.moonligh.caseanalysis.service.caseanalysis.slo.AnalysisRunBudgetFactory budgetFactory;
    @org.springframework.beans.factory.annotation.Autowired(required = false)
    private com.moonligh.caseanalysis.service.caseanalysis.quality.FinalNodeQualityReconciler finalNodeQualityReconciler;
    @org.springframework.beans.factory.annotation.Autowired(required = false)
    private com.moonligh.caseanalysis.service.caseanalysis.quality.EvidenceSnapshotCitationGate evidenceSnapshotCitationGate;
    @org.springframework.beans.factory.annotation.Autowired(required = false)
    private com.moonligh.caseanalysis.service.caseanalysis.projection.ResultProjectionOrchestrator
            resultProjectionOrchestrator =
                    new com.moonligh.caseanalysis.service.caseanalysis.projection.ResultProjectionOrchestrator();

    public CaseAnalysisResultComposite(
            DualPathLegalRagService dualPathLegalRagService,
            CaseAnalysisCitationGate citationGate,
            CaseAnalysisSupport support,
            List<ResultTabHandler> resultTabHandlers,
            QualityGuardAgent qualityGuardAgent,
            ObjectMapper objectMapper,
            CaseAnalysisSessionRepository repository,
            CaseAnalysisPromptCatalog promptCatalog,
            GuardResultMerger guardResultMerger,
            EvidenceAttachmentGate evidenceAttachmentGate, EvidenceBlockCanonicalizer evidenceBlockCanonicalizer,
            DisclaimerAndWordingGate disclaimerAndWordingGate,
            GuardIssueNormalizer guardIssueNormalizer,
            LockedFactsConsistencyGate lockedFactsConsistencyGate,
            JudgmentSampleRetrievalService judgmentSampleRetrievalService,
            @Qualifier(CaseAnalysisPipelineConfiguration.RESULT_TAB_EXECUTOR)
                    ExecutorService resultTabExecutor,
            CaseAnalysisSessionUsageSummary usageSummary,
            CaseAnalysisLlmJsonGate jsonGate, P11UpstreamRepairPolicy upstreamRepairPolicy,
            P11UpstreamRepairWorker upstreamRepairWorker, CaseContextCompiler contextCompiler, ToolEvidenceConsistencyGate toolEvidenceConsistencyGate,
            EvidenceResolverRegistry evidenceResolverRegistry, MaterialFactQuery materialFactQuery,
            CitationExactHitGate citationExactHitGate, MinimumDeliverableGate minimumDeliverableGate,
            ResultStructureCanonicalizer resultStructureCanonicalizer,
            PartyNameConsistencyGate partyNameConsistencyGate,
            AttachmentCoverageGate attachmentCoverageGate, SourceIdBackfiller sourceIdBackfiller,
            CaseAnalysisClosureProperties closureProperties,
            @org.springframework.beans.factory.annotation.Autowired(required = false)
                    DualWriteNodeRunFacade dualWriteNodeRunFacade,
            @org.springframework.beans.factory.annotation.Autowired(required = false)
                    DualWriteResultVersionFacade dualWriteResultVersionFacade,
            PkuLawProperties pkuLawProperties,
            @org.springframework.beans.factory.annotation.Autowired(required = false)
                    PaymentPlanConsistencyGate paymentPlanConsistencyGate) {
        this.dualPathLegalRagService = dualPathLegalRagService;
        this.citationGate = citationGate;
        this.support = support;
        this.resultTabHandlers = resultTabHandlers;
        this.qualityGuardAgent = qualityGuardAgent;
        this.objectMapper = objectMapper;
        this.repository = repository;
        this.promptCatalog = promptCatalog;
        this.guardResultMerger = guardResultMerger;
        this.evidenceAttachmentGate = evidenceAttachmentGate;
        this.evidenceBlockCanonicalizer = evidenceBlockCanonicalizer;
        this.disclaimerAndWordingGate = disclaimerAndWordingGate;
        this.guardIssueNormalizer = guardIssueNormalizer;
        this.lockedFactsConsistencyGate = lockedFactsConsistencyGate;
        this.judgmentSampleRetrievalService = judgmentSampleRetrievalService;
        this.resultTabExecutor = resultTabExecutor;
        this.usageSummary = usageSummary;
        this.jsonGate = jsonGate;
        this.upstreamRepairPolicy = upstreamRepairPolicy;
        this.upstreamRepairWorker = upstreamRepairWorker;
        this.contextCompiler = contextCompiler;
        this.toolEvidenceConsistencyGate = toolEvidenceConsistencyGate;
        this.evidenceResolverRegistry = evidenceResolverRegistry;
        this.materialFactQuery = materialFactQuery;
        this.citationExactHitGate = citationExactHitGate;
        this.minimumDeliverableGate = minimumDeliverableGate;
        this.resultStructureCanonicalizer = resultStructureCanonicalizer;
        this.partyNameConsistencyGate = partyNameConsistencyGate;
        this.attachmentCoverageGate = attachmentCoverageGate;
        this.sourceIdBackfiller = sourceIdBackfiller;
        this.closureProperties = closureProperties;
        this.dualWriteNodeRunFacade = dualWriteNodeRunFacade;
        this.dualWriteResultVersionFacade = dualWriteResultVersionFacade;
        this.pkuLawProperties = pkuLawProperties;
        this.paymentPlanConsistencyGate = paymentPlanConsistencyGate == null
                ? new PaymentPlanConsistencyGate()
                : paymentPlanConsistencyGate;
    }

    /** 执行：检索 → 并行五成果 → 质检落库 */
    public void run(CaseAnalysisContext ctx) {
        CaseAnalysisSessionDocument doc = ctx.getDoc();
        validateProjectionInput(doc);
        if (doc.getOrganize() == null || doc.getDisputes() == null || doc.getDisputes().isEmpty()) {
            throw new IllegalArgumentException("请先完成案情梳理与争议焦点");
        }
        if (!Boolean.TRUE.equals(doc.getOrganize().getCanRunDownstream())) {
            throw new IllegalStateException("P03_NOT_READY: " + doc.getOrganize().getReadinessCode()
                    + "，不得运行 P06–P10");
        }
        if (ctx.getAnalysisRunBudget() == null && budgetFactory != null) {
            ctx.setAnalysisRunBudget(
                    com.moonligh.caseanalysis.service.caseanalysis.quality.QualitySloBridge.resolveBudget(
                            budgetFactory, doc));
        }
        com.moonligh.caseanalysis.service.caseanalysis.quality.QualitySloBridge.applyTimeoutIfNeeded(
                doc, ctx.getAnalysisRunBudget());
        prepareResultsContext(ctx);
        CaseGuardResult priorGuard = doc.getGuard();
        boolean canKeepOld = canKeepOldOnFailure(doc, ctx.getRegenTabCode());
        try {
            CaseAnalysisInvocationLog.stageWithSession(
                    doc.getSessionId(), "④法律意见", "开始", "检索→五成果并行→质检");
            boolean allowResultTabs = ctx.getAnalysisRunBudget() == null
                    || ctx.getAnalysisRunBudget().allowStart(
                            com.moonligh.caseanalysis.domain.caseanalysis.enums.NodeWorkClass.LONG)
                    || ctx.getAnalysisRunBudget().allowStart(
                            com.moonligh.caseanalysis.domain.caseanalysis.enums.NodeWorkClass.SHORT);
            ensureQueryPlanToolScope(doc);
            observeSpan(ExecutionSpanCatalog.QUERY_PLAN, () -> prepareRetrieval(ctx));
            validateProjectionReadiness(doc);
            awaitExactStatuteWindow(ctx);
            CaseAnalysisStepTransitionLog.logResultsInput(doc.getSessionId(), ctx);
            // 260/280 阶梯：不允许启动时跳过 P06–P10，仍跑 P11 形成一致阻断原因
            if (allowResultTabs) {
                runTabsParallel(ctx);
            } else {
                for (var tab : com.moonligh.caseanalysis.service.caseanalysis.projection.ResultProjectionTab.values()) {
                    resultProjectionOrchestrator.markSkipped(ctx, tab, "RESULT_STAGE_BUDGET");
                    String key = projectionTabKey(tab);
                    ctx.getTabExecutions().put(
                            key, TabExecutionResult.failed("STAGE_BUDGET", "确定性投影因成果预算跳过"));
                }
                CaseAnalysisInvocationLog.stageWithSession(
                        doc.getSessionId(), "④法律意见", "预算阶梯跳过成果Tab",
                        String.valueOf(ctx.getAnalysisRunBudget() == null
                                ? ""
                                : ctx.getAnalysisRunBudget().status()));
            }
            postProcessAndGuard(ctx);
        } catch (RuntimeException e) {
            if (canKeepOld) {
                finishKeepOldAfterFailure(ctx, priorGuard, e);
                return;
            }
            persistFirstRunFailure(doc, ctx.getRegenTabCode(), e.getMessage());
            throw e;
        } catch (Exception e) {
            if (canKeepOld) {
                finishKeepOldAfterFailure(ctx, priorGuard, e);
                return;
            }
            persistFirstRunFailure(doc, ctx.getRegenTabCode(), e.getMessage());
            throw new IllegalStateException("成果生成失败：" + e.getMessage(), e);
        }
    }

    private static String projectionTabKey(
            com.moonligh.caseanalysis.service.caseanalysis.projection.ResultProjectionTab tab) {
        return switch (tab) {
            case P06 -> "judgment";
            case P07 -> "lawApply";
            case P08 -> "opinion";
            case P09 -> "evidence";
            case P10 -> "extend";
        };
    }

    static void validateProjectionInput(CaseAnalysisSessionDocument doc) {
        var readiness = IssueConclusionProjectionContext.preflightReadiness(doc);
        if (readiness == IssueConclusionProjectionContext.Readiness.P05_NOT_READY) {
            throw new IllegalStateException(
                    "P05_NOT_READY: " + IssueConclusionProjectionContext.preflightReadinessMessage(doc));
        }
        if (readiness == IssueConclusionProjectionContext.Readiness.STALE_RESULT) {
            throw new IllegalStateException(
                    "STALE_RESULT: " + IssueConclusionProjectionContext.preflightReadinessMessage(doc));
        }
    }

    static void validateProjectionReadiness(CaseAnalysisSessionDocument doc) {
        var readiness = IssueConclusionProjectionContext.readiness(doc);
        if (readiness != IssueConclusionProjectionContext.Readiness.READY) {
            throw new IllegalStateException(
                    readiness.name() + ": " + IssueConclusionProjectionContext.readinessMessage(doc));
        }
    }

    /**
     * repair child run 后只审计当前成果，不触发检索或 P06–P10 生成。
     * 这是 repair 成功的业务收口，避免旧 guard revision 继续阻断新成果。
     */
    public CaseGuardResult reAuditFromRepair(CaseAnalysisSessionDocument doc, String repairJobId) {
        if (doc == null || doc.getResults() == null) {
            throw new IllegalArgumentException("二次质检缺少会话成果");
        }
        CaseAnalysisResultVersionSupport.promoteAuditOnlyVersion(doc);
        CaseAnalysisContext ctx = new CaseAnalysisContext();
        ctx.setSessionId(doc.getSessionId());
        ctx.setDoc(doc);
        ctx.setResults(doc.getResults());
        ctx.setRetrievalRunId(doc.getRetrievalRunId());
        ctx.setStatuteHits(doc.getStatuteHits() == null ? new ArrayList<>() : new ArrayList<>(doc.getStatuteHits()));
        ctx.setCaseHits(doc.getCaseHits() == null ? new ArrayList<>() : new ArrayList<>(doc.getCaseHits()));
        ctx.setResultPayload(Map.of("repairAudit", true, "repairJobId", repairJobId == null ? "" : repairJobId));
        CaseAnalysisResults raw = CaseAnalysisResultVersionSupport.copyResults(ctx.getResults());
        try {
            CaseGuardResult guard = runQualityGuard(ctx, ctx.getResults(), raw);
            doc.setResults(ctx.getResults());
            doc.setGuard(guard);
            CaseAnalysisResultVersionSupport.applyGuardTabOutcomes(doc.getResultsMeta(), guard);
            persist(doc);
            return guard;
        } catch (Exception e) {
            throw new IllegalStateException("P11 二次质检失败：" + e.getMessage(), e);
        }
    }

    public CaseGuardResult reAuditCoordinated(CaseAnalysisSessionDocument doc) {
        coordinatedWrite.set(true);
        try {
            return reAuditFromRepair(doc, null);
        } finally {
            coordinatedWrite.remove();
        }
    }

    private void persist(CaseAnalysisSessionDocument doc) {
        if (!Boolean.TRUE.equals(coordinatedWrite.get())) {
            repository.update(doc);
        }
    }

    /** 双路径检索一次，组装共享载荷（fork 前串行）；优先复用争议层命中。 */
    private void prepareRetrieval(CaseAnalysisContext ctx) {
        CaseAnalysisSessionDocument doc = ctx.getDoc();
        if (caseLedgerProjector != null) caseLedgerProjector.refresh(doc);
        // 法规与类案的检索意图不能复用同一段原始争点文本：法规关心规范要件，
        // 类案关心案由、争点和决定性履约事实。仅在 P04 快照不可复用时走这里，
        // 因此必须保持与争议层 LegalRetrievalTools 相同的分路语义。
        String statutePrimary = support.buildRagPrimary(doc);
        String casePrimary = support.buildSimilarCasePrimary(doc);
        List<String> statuteIssues = support.buildStatuteIssueQueries(doc);
        List<String> caseIssues = support.buildSimilarCaseIssueQueries(doc);
        List<String> limitedStatuteIssues = SessionRetrievalReuse.limitIssues(statuteIssues, pkuLawProperties);
        List<String> limitedCaseIssues = SessionRetrievalReuse.limitIssues(caseIssues, pkuLawProperties);
        List<DocumentPanelItem> statutes;
        List<DocumentPanelItem> cases;
        if (SessionRetrievalReuse.shouldReuse(pkuLawProperties, doc)) {
            CaseAnalysisInvocationLog.thirdPartyStart(
                    "复用争议层检索",
                    "statutes="
                            + (doc.getStatuteHits() == null ? 0 : doc.getStatuteHits().size())
                            + " cases="
                            + (doc.getCaseHits() == null ? 0 : doc.getCaseHits().size()));
            statutes = SessionRetrievalReuse.copyStatutes(doc);
            cases = SessionRetrievalReuse.copyCases(doc);
            CaseAnalysisInvocationLog.thirdPartyComplete(
                    "复用争议层检索",
                    0L,
                    "statutes=" + statutes.size() + " cases=" + cases.size() + " mcpSkipped=true");
        } else {
            long t0 = System.currentTimeMillis();
            CaseAnalysisInvocationLog.thirdPartyStart(
                    "双路法条检索",
                    "primary=" + CaseAnalysisInvocationLog.preview(statutePrimary)
                            + " issues=" + limitedStatuteIssues.size());
            statutes = observeSpan(
                    ExecutionSpanCatalog.NORMATIVE_SEARCH,
                    () -> dualPathLegalRagService.searchStatutesDual(statutePrimary, limitedStatuteIssues));
            CaseAnalysisInvocationLog.thirdPartyComplete(
                    "双路法条检索",
                    System.currentTimeMillis() - t0,
                    "statutes=" + (statutes == null ? 0 : statutes.size()));
            t0 = System.currentTimeMillis();
            CaseAnalysisInvocationLog.thirdPartyStart(
                    "双路类案检索",
                    "primary=" + CaseAnalysisInvocationLog.preview(casePrimary)
                            + " issues=" + limitedCaseIssues.size());
            cases = observeSpan(
                    ExecutionSpanCatalog.CASE_SEARCH,
                    () -> dualPathLegalRagService.searchCasesDual(casePrimary, limitedCaseIssues, doc));
            CaseAnalysisInvocationLog.thirdPartyComplete(
                    "双路类案检索",
                    System.currentTimeMillis() - t0,
                    "cases=" + (cases == null ? 0 : cases.size()));
            if (statutes != null) {
                doc.setStatuteHits(new ArrayList<>(statutes));
            }
            if (cases != null) {
                doc.setCaseHits(new ArrayList<>(cases));
            }
        }
        // 裁判预测专用同院/同法官样本：已有则复用，避免 repair 再打关键词 MCP。
        List<DocumentPanelItem> judgmentSamples;
        if (SessionRetrievalReuse.enabled(pkuLawProperties)
                && doc.getJudgmentCaseHits() != null
                && !doc.getJudgmentCaseHits().isEmpty()) {
            judgmentSamples = new ArrayList<>(doc.getJudgmentCaseHits());
        } else {
            judgmentSamples = judgmentSampleRetrievalService.retrieve(doc);
            doc.setJudgmentCaseHits(judgmentSamples == null ? new ArrayList<>() : judgmentSamples);
        }
        String contractContext = String.valueOf(doc.getOrganize() == null ? "" : doc.getOrganize().getCauseOfAction())
                + " " + String.valueOf(doc.getSync() == null ? "" : doc.getSync().getSummary());
        boolean contractCase = contractContext.contains("合同") || contractContext.contains("买卖")
                || contractContext.contains("采购") || contractContext.contains("租赁");
        List<DocumentPanelItem> admissibleStatutes = contractCase
                ? LawApplyHitFilter.filterStatutesForContract(statutes, contractContext)
                : LawApplyHitFilter.filterStatutes(statutes);
        List<DocumentPanelItem> issueRelevantStatutes = LawApplyHitFilter.filterStatutesForIssues(
                admissibleStatutes, contractContext, statuteIssues);
        // P07 只接收已完成 title + articleNo + FullText + 时效过滤的条文；
        // 未闭环候选仍保留在 doc.statuteHits，供后续精确取条和审计追溯。
        ctx.setStatuteHits(LawApplyHitFilter.filterVerifiedStatutes(issueRelevantStatutes));
        ctx.setCaseHits(LawApplyHitFilter.filterCases(cases, contractContext, caseIssues));
        String runId = StringUtils.hasText(doc.getRetrievalRunId())
                ? doc.getRetrievalRunId()
                : UUID.randomUUID().toString().replace("-", "");
        ctx.setRetrievalRunId(runId);
        doc.setRetrievalRunId(runId);
        RetrievalHitIdAssigner.assignStatutes(ctx.getStatuteHits(), runId);
        RetrievalHitIdAssigner.assignCases(ctx.getCaseHits(), runId);
        RetrievalHitIdAssigner.assignCases(doc.getJudgmentCaseHits(), runId);
        evidenceSnapshotProjector.refresh(doc, ctx.getStatuteHits(), ctx.getCaseHits());

        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("organize", doc.getOrganize());
        payload.put("disputes", doc.getDisputes());
        LockedFactsView locked = LockedFactsView.from(doc.getOrganize());
        payload.put("lockedFacts", locked.toPayloadMap());
        String rulesBlock = locked.rulesBlock();
        if (StringUtils.hasText(rulesBlock)) {
            payload.put("口径硬约束", rulesBlock);
        }
        payload.put("检索命中", Map.of("statutes", ctx.getStatuteHits(), "cases", ctx.getCaseHits()));
        payload.put("retrievalRunId", runId);
        // 前端/审校可按争点展示 query、候选数、精确条文闭环与未完成原因。
        payload.put("retrievalPlans", doc.getRetrievalPlans() == null ? List.of() : doc.getRetrievalPlans());
        payload.put("retrievalClosures", doc.getRetrievalClosures() == null ? List.of() : doc.getRetrievalClosures());
        if (ctx.getStatuteHits().isEmpty() && ctx.getCaseHits().isEmpty()) {
            payload.put(
                    "检索说明",
                    "无已核验法规条文或可审计类案；禁止编造法条条号与案号。法规候选如无条号/原文，必须先精确取条后才能进入 P07。");
        }
        ctx.setResultPayload(payload);
    }

    /** 绑定 staging：重分析写 pending*，首次写 results。 */
    private void prepareResultsContext(CaseAnalysisContext ctx) {
        CaseAnalysisSessionDocument doc = ctx.getDoc();
        if (doc.getPendingResultVersion() != null && doc.getPendingResults() != null) {
            ctx.setResults(doc.getPendingResults());
            return;
        }
        if (ctx.getRegenTabCode() != null && doc.getPendingResults() != null) {
            ctx.setResults(doc.getPendingResults());
            return;
        }
        if (doc.getResults() == null) {
            doc.setResults(new CaseAnalysisResults());
        }
        ctx.setResults(doc.getResults());
    }

    /**
     * fork：五成果并行；单 Tab 重跑则只跑一支。
     * <p>各 Handler 写入 {@link CaseAnalysisResults} 不同字段，写入口需自同步（见各 Handler）。
     */
    private void runTabsParallel(CaseAnalysisContext ctx) {
        List<ResultTabHandler> ordered = resultTabHandlers.stream()
                .sorted(Comparator.comparing(h -> h.tab().getCode()))
                .collect(Collectors.toList());
        CaseAnalysisResultTabEnum onlyTab = CaseAnalysisResultTabEnum.getByCode(ctx.getRegenTabCode());
        List<ResultTabHandler> toRun = ordered.stream()
                .filter(h -> onlyTab == null || h.tab() == onlyTab)
                .collect(Collectors.toList());
        if (toRun.isEmpty()) {
            return;
        }
        CaseAnalysisSessionDocument doc = ctx.getDoc();
        Map<ResultTabHandler, String> runIds = new IdentityHashMap<>();
        for (ResultTabHandler handler : toRun) {
            String promptNode = promptNodeForTab(handler.tab());
            String targetRef = "tab=" + handler.tab().getTab();
            runIds.put(handler, startResultTabRun(doc, promptNode, targetRef));
        }
        persist(doc);

        long resultsTotalMs = sloProperties == null ? 150_000L : Math.max(1L, sloProperties.getResultsTotalMs());
        if (ctx.getAnalysisRunBudget() != null) {
            long child = ctx.getAnalysisRunBudget().childBudgetMs(
                    resultsTotalMs,
                    com.moonligh.caseanalysis.service.caseanalysis.slo.AnalysisRunBudget.DEFAULT_P11_RESERVE_MS);
            resultsTotalMs = Math.max(1_000L, Math.min(resultsTotalMs, child));
        }
        com.moonligh.caseanalysis.service.caseanalysis.slo.StageDeadline stageDeadline = null;
        if (sloProperties == null || sloProperties.isStageDeadlineEnabled()) {
            stageDeadline = com.moonligh.caseanalysis.service.caseanalysis.slo.StageDeadline.start(
                    (doc.getSessionId() == null ? "results" : doc.getSessionId()) + ":RESULTS",
                    resultsTotalMs,
                    resultsTotalMs,
                    resultsTotalMs,
                    resultsTotalMs);
        }

        if (toRun.size() == 1) {
            ResultTabHandler handler = toRun.get(0);
            CaseAnalysisInvocationLog.stage("④法律意见", "单Tab生成", handler.tab().name());
            runTabWorker(ctx, handler, runIds.get(handler), stageDeadline);
            return;
        }
        CaseAnalysisInvocationLog.stage(
                "④法律意见",
                "五成果并行fork",
                toRun.stream().map(h -> h.tab().name()).collect(Collectors.joining(",")));
        int maxConcurrent = sloProperties == null ? 3 : Math.max(1, sloProperties.getResultsMaxConcurrent());
        long acquireMs = sloProperties == null ? 30_000L : Math.max(1L, sloProperties.getResultsAcquireTimeoutMs());
        com.moonligh.caseanalysis.service.caseanalysis.pipeline.result.ResultsStageBudget budget =
                new com.moonligh.caseanalysis.service.caseanalysis.pipeline.result.ResultsStageBudget(
                        Math.min(maxConcurrent, toRun.size()), acquireMs, resultsTotalMs);
        List<CompletableFuture<Void>> futures = new ArrayList<>(toRun.size());
        for (ResultTabHandler handler : toRun) {
            String runId = runIds.get(handler);
            com.moonligh.caseanalysis.service.caseanalysis.slo.StageDeadline deadlineRef = stageDeadline;
            futures.add(CompletableFuture.runAsync(
                    wrapAsync(() -> {
                        boolean acquired = false;
                        try {
                            if (budget.expired()
                                    || (deadlineRef != null && deadlineRef.remainingTotalMs() <= 0L)) {
                                markResultTabBudgetFail(ctx, doc, handler, runId,
                                        "STAGE_DEADLINE", "成果阶段墙钟预算耗尽");
                                return;
                            }
                            acquired = budget.tryAcquire();
                            if (!acquired) {
                                String code = budget.expired()
                                                || (deadlineRef != null && deadlineRef.remainingTotalMs() <= 0L)
                                        ? "STAGE_DEADLINE"
                                        : "STAGE_BUDGET";
                                String msg = "STAGE_DEADLINE".equals(code)
                                        ? "成果阶段墙钟预算耗尽"
                                        : "成果阶段并发预算耗尽";
                                markResultTabBudgetFail(ctx, doc, handler, runId, code, msg);
                                return;
                            }
                            if (budget.expired()
                                    || (deadlineRef != null && deadlineRef.remainingTotalMs() <= 0L)) {
                                markResultTabBudgetFail(ctx, doc, handler, runId,
                                        "STAGE_DEADLINE", "成果阶段墙钟预算耗尽");
                                return;
                            }
                            runTabWorker(ctx, handler, runId, deadlineRef);
                        } catch (InterruptedException ie) {
                            Thread.currentThread().interrupt();
                            throw new IllegalStateException("成果并发等待被中断", ie);
                        } finally {
                            if (acquired) {
                                budget.release();
                            }
                        }
                    }),
                    resultTabExecutor));
        }
        long joinWaitMs = stageDeadline == null
                ? resultsTotalMs
                : Math.max(1L, stageDeadline.remainingTotalMs());
        try {
            CompletableFuture.allOf(futures.toArray(CompletableFuture[]::new))
                    .orTimeout(joinWaitMs + 1_000L, TimeUnit.MILLISECONDS)
                    .join();
        } catch (CompletionException e) {
            Throwable c = e.getCause() == null ? e : e.getCause();
            if (c instanceof TimeoutException) {
                for (CompletableFuture<Void> f : futures) {
                    f.cancel(true);
                }
                CaseAnalysisInvocationLog.stage("④法律意见", "五成果并行join", "STAGE_DEADLINE");
                return;
            }
            if (c instanceof RuntimeException re) {
                throw re;
            }
            throw new IllegalStateException("成果并行生成失败：" + c.getMessage(), c);
        }
        CaseAnalysisInvocationLog.stage("④法律意见", "五成果并行join", "完成");
    }

    /**
     * fork 前最多等待 {@code p07PreWindowMs} 做精确取条；超时后仍用「未取得具体条文」安全路径继续。
     */
    private void awaitExactStatuteWindow(CaseAnalysisContext ctx) {
        if (ctx == null || ctx.getDoc() == null) {
            return;
        }
        long windowMs = sloProperties == null ? 20_000L : Math.max(0L, sloProperties.getP07PreWindowMs());
        if (windowMs <= 0L || statuteResolutionTaskRunner == null) {
            return;
        }
        CaseAnalysisSessionDocument doc = ctx.getDoc();
        if (doc.getStatuteResolutionTasks() == null || doc.getStatuteResolutionTasks().isEmpty()) {
            return;
        }
        long deadline = System.currentTimeMillis() + windowMs;
        int rounds = 0;
        while (System.currentTimeMillis() < deadline && hasOpenStatuteTasks(doc)) {
            rounds++;
            statuteResolutionTaskRunner.runPending(doc);
            com.moonligh.caseanalysis.service.caseanalysis.retrieval.StatuteResolutionClosureUpdater.refresh(doc);
            if (!hasOpenStatuteTasks(doc)) {
                break;
            }
            try {
                Thread.sleep(200L);
            } catch (InterruptedException ie) {
                Thread.currentThread().interrupt();
                break;
            }
        }
        // 刷新 ctx 法规命中，供 P07 只消费已核验条文
        List<DocumentPanelItem> statutes = doc.getStatuteHits() == null
                ? List.of()
                : new ArrayList<>(doc.getStatuteHits());
        ctx.setStatuteHits(LawApplyHitFilter.filterVerifiedStatutes(statutes));
        CaseAnalysisInvocationLog.stage(
                "④法律意见",
                "P07精确取条窗口",
                "windowMs=" + windowMs
                        + " rounds=" + rounds
                        + " verified=" + (ctx.getStatuteHits() == null ? 0 : ctx.getStatuteHits().size()));
    }

    private static boolean hasOpenStatuteTasks(CaseAnalysisSessionDocument doc) {
        if (doc.getStatuteResolutionTasks() == null) {
            return false;
        }
        for (var task : doc.getStatuteResolutionTasks()) {
            if (task == null || task.getState() == null) {
                continue;
            }
            String state = task.getState();
            if ("CITABLE_FOR_P07".equals(state)
                    || "SNAPSHOT_FROZEN".equals(state)
                    || "REJECTED".equals(state)
                    || "TECHNICAL_FAILED".equals(state)
                    || "MANUAL_REQUIRED".equals(state)) {
                continue;
            }
            return true;
        }
        return false;
    }

    private void runTabWorker(CaseAnalysisContext ctx, ResultTabHandler handler, String runId) {
        runTabWorker(ctx, handler, runId, null);
    }

    private void runTabWorker(
            CaseAnalysisContext ctx,
            ResultTabHandler handler,
            String runId,
            com.moonligh.caseanalysis.service.caseanalysis.slo.StageDeadline stageDeadline) {
        CaseAnalysisSessionDocument doc = ctx.getDoc();
        String tabKey = CaseAnalysisResultVersionSupport.metaKey(handler.tab());
        claimResultTabRun(runId);
        com.moonligh.caseanalysis.service.caseanalysis.slo.NodeRunTimingContext.bind(doc, runId);
        if (stageDeadline != null) {
            com.moonligh.caseanalysis.service.caseanalysis.slo.StageDeadlineContext.bind(stageDeadline);
        }
        try {
            if (stageDeadline != null && stageDeadline.remainingTotalMs() <= 0L) {
                throw new com.moonligh.caseanalysis.service.caseanalysis.slo.DeadlineExceededException(
                        "GENERATION", stageDeadline.stageRunId());
            }
            attachFactEvidence(doc, runId, promptNodeForTab(handler.tab()));
            if (ctx.getAnalysisRunBudget() != null) {
                CaseAnalysisNodeRunSupport.bindBudget(doc, runId, ctx.getAnalysisRunBudget());
            }
            handler.handle(ctx);
            if (evidenceSnapshotCitationGate != null) {
                evidenceSnapshotCitationGate.validateAndTrim(ctx, promptNodeForTab(handler.tab()));
            }
            TabExecutionResult recovery = ctx.getTabExecutions().get(tabKey);
            boolean recovered = recovery != null && !TabExecutionResult.MODEL_OK.equals(recovery.outcome());
            synchronized (doc) {
                Map<String, Object> tabMeta = new LinkedHashMap<>();
                tabMeta.put("tab", handler.tab().getTab() == null ? "" : handler.tab().getTab());
                if (recovered) {
                    tabMeta.put("outcome", recovery.outcome() == null ? "" : recovery.outcome());
                    tabMeta.put(
                            "failurePhase",
                            recovery.failurePhase() == null ? "" : recovery.failurePhase());
                    tabMeta.put(
                            "recoveryMessage",
                            recovery.errorMessage() == null ? "" : recovery.errorMessage());
                }
                succeedResultTabRun(doc, runId, tabMeta);
                scoreResultTab(ctx, handler.tab(), runId, recovered);
                persist(doc);
            }
            if (!recovered) {
                ctx.getTabExecutions().put(tabKey, TabExecutionResult.succeeded());
            }
        } catch (Exception e) {
            String msg = safeExceptionMessage(e);
            String failCode = e instanceof com.moonligh.caseanalysis.service.caseanalysis.slo.DeadlineExceededException
                    ? "STAGE_DEADLINE"
                    : "TAB_FAILED";
            synchronized (doc) {
                Map<String, Object> failMeta = new LinkedHashMap<>();
                failMeta.put(
                        "failurePhase",
                        failCode.equals("STAGE_DEADLINE") ? "GENERATION" : "HANDLER");
                failMeta.put("exceptionType", e.getClass().getName());
                failMeta.put("tab", handler.tab().getTab() == null ? "" : handler.tab().getTab());
                CaseAnalysisNodeRunSupport.mergeMeta(doc, runId, failMeta);
                failResultTabRun(doc, runId, failCode, msg);
                persist(doc);
            }
            boolean hasPayload = CaseAnalysisResultVersionSupport.hasTabPayload(ctx.getResults(), tabKey);
            String node = promptNodeForTab(handler.tab());
            if (hasPayload) {
                String mapped = com.moonligh.caseanalysis.service.caseanalysis.retrieval.RecoveryRecorder.mapFromFallback(
                        TabExecutionResult.FALLBACK_OK, "HANDLER");
                ctx.getTabExecutions().put(tabKey, TabExecutionResult.ruleBased("HANDLER", msg));
                if (recoveryRecorder != null) {
                    recoveryRecorder.record(
                            doc, node, doc.getRetrievalRunId(), "MODEL_OUTPUT", "TAB_HANDLER_EXCEPTION",
                            List.of(com.moonligh.caseanalysis.domain.caseanalysis.model.RecoveryRecord.RecoveryAttempt.of("ORIGINAL", "FAILED"),
                                    com.moonligh.caseanalysis.domain.caseanalysis.model.RecoveryRecord.RecoveryAttempt.of("PAYLOAD_KEEP", "SUCCESS")),
                            mapped, "保留已生成载荷，禁止无原因 FALLBACK_OK");
                }
                scoreResultTab(ctx, handler.tab(), runId, true);
            } else {
                ctx.getTabExecutions().put(tabKey, TabExecutionResult.failed(
                        failCode.equals("STAGE_DEADLINE") ? "STAGE_DEADLINE" : "HANDLER", msg));
                if (recoveryRecorder != null) {
                    recoveryRecorder.record(
                            doc, node, doc.getRetrievalRunId(), "MODEL_OUTPUT", "TAB_HANDLER_EXCEPTION",
                            List.of(com.moonligh.caseanalysis.domain.caseanalysis.model.RecoveryRecord.RecoveryAttempt.of("ORIGINAL", "FAILED")),
                            com.moonligh.caseanalysis.service.caseanalysis.retrieval.RecoveryRecorder.TECHNICAL_FAILED,
                            "无可用载荷，技术失败");
                }
                synchronized (ctx.getTabFailures()) {
                    ctx.getTabFailures().put(tabKey, msg);
                }
            }
        } finally {
            com.moonligh.caseanalysis.service.caseanalysis.slo.NodeRunTimingContext.clear();
            com.moonligh.caseanalysis.service.caseanalysis.slo.StageDeadlineContext.clear();
        }
    }

    /** P06–P10 均在调用模型前按事实 ID 获取最小证据集，node run 只保存定位而不复制原文。 */
    private void attachFactEvidence(CaseAnalysisSessionDocument doc, String runId, String nodeCode) {
        if (doc == null || doc.getAttachmentIds() == null || doc.getAttachmentIds().isEmpty()) return;
        try {
            List<String> ids = materialFactQuery.findFactIdsForAttachments(doc.getAttachmentIds(), 12);
            if (ids.isEmpty()) return;
            EvidenceRequest request = new EvidenceRequest(); request.setSessionId(doc.getSessionId()); request.setNodeCode(nodeCode);
            request.setTraceId(runId); request.setFactIds(ids); request.setLimit(12);
            var evidence = evidenceResolverRegistry.resolveAll(request);
            List<Map<String, Object>> trace = evidence.stream().map(e -> Map.<String, Object>of("sourceId", e.getSourceId(), "locator", e.getLocator(), "factIds", e.getFactIds(), "toolType", e.getToolType())).toList();
            CaseAnalysisNodeRunSupport.mergeMeta(doc, runId, Map.of("toolEvidence", trace));
        } catch (Exception e) { CaseAnalysisNodeRunSupport.mergeMeta(doc, runId, Map.of("toolEvidenceError", e.getMessage() == null ? "unavailable" : e.getMessage())); }
    }

    private void registerRetrievalTrace(CaseAnalysisSessionDocument doc, String runId, CaseAnalysisContext ctx) {
        if (doc == null || ctx == null) {
            return;
        }
        List<Map<String, Object>> trace = new ArrayList<>();
        if (doc.getNodeRuns() != null) {
            for (var run : doc.getNodeRuns()) {
                if (run == null || !runId.equals(run.getRunId()) || run.getMeta() == null) {
                    continue;
                }
                Object existing = run.getMeta().get("toolEvidence");
                if (existing instanceof List<?> list) {
                    for (Object item : list) {
                        if (item instanceof Map<?, ?> map) {
                            Map<String, Object> copy = new LinkedHashMap<>();
                            map.forEach((k, v) -> copy.put(String.valueOf(k), v));
                            trace.add(copy);
                        }
                    }
                }
                break;
            }
        }
        if (ctx.getStatuteHits() != null) {
            for (DocumentPanelItem hit : ctx.getStatuteHits()) {
                if (hit == null) {
                    continue;
                }
                trace.add(Map.of(
                        "sourceId",
                        StringUtils.hasText(hit.getRetrievalHitId()) ? hit.getRetrievalHitId() : "retrieval:law",
                        "toolType",
                        "RAG",
                        "locator",
                        (hit.getName() == null ? "" : hit.getName()) + (hit.getArticleNo() == null ? "" : hit.getArticleNo())));
            }
        }
        if (ctx.getCaseHits() != null) {
            for (DocumentPanelItem hit : ctx.getCaseHits()) {
                if (hit == null) {
                    continue;
                }
                trace.add(Map.of(
                        "sourceId",
                        StringUtils.hasText(hit.getRetrievalHitId()) ? hit.getRetrievalHitId() : "retrieval:case",
                        "toolType",
                        "RAG",
                        "locator",
                        hit.getCaseNo() == null ? "" : hit.getCaseNo()));
            }
        }
        if (trace.isEmpty()) {
            return;
        }
        CaseAnalysisNodeRunSupport.mergeMeta(doc, runId, Map.of("toolEvidence", trace));
    }

    private String startP11Run(CaseAnalysisSessionDocument doc) {
        if (dualWriteNodeRunFacade != null) {
            return dualWriteNodeRunFacade.startNode(doc, "RESULTS", "P11", "SESSION", null);
        }
        return CaseAnalysisNodeRunSupport.start(doc, "RESULTS", "P11", null);
    }

    /**
     * STEP3 异步线程常缺 frozen runId/traceId；工具策略在缺上下文时会直接拒绝检索。
     * 这里补齐 Trace + QUERY_PLAN Run，使 CASE_ANALYSIS_RETRIEVAL 能通过授权。
     */
    private void ensureQueryPlanToolScope(CaseAnalysisSessionDocument doc) {
        if (executionTraceScope == null || doc == null) {
            return;
        }
        ExecutionTraceScope.Handle handle = executionTraceScope.current();
        if (!StringUtils.hasText(handle.traceId())) {
            String actionId = StringUtils.hasText(doc.getAsyncJobId())
                    ? doc.getAsyncJobId()
                    : "query-plan-" + doc.getSessionId();
            executionTraceScope.openTrace(doc.getSessionId(), actionId, "STEP3_NEXT");
            handle = executionTraceScope.current();
        }
        if (!StringUtils.hasText(handle.runId()) || !"QUERY_PLAN".equals(handle.nodeCode())) {
            Integer version = doc.getPendingResultVersion() != null
                    ? doc.getPendingResultVersion()
                    : doc.getResultVersion();
            executionTraceScope.openRun(
                    handle.runId(),
                    "QUERY_PLAN",
                    "STAGE",
                    "prepareRetrieval",
                    "fact-v" + (version == null ? 0 : version));
        } else {
            executionTraceScope.attachExistingRun(handle.runId(), "QUERY_PLAN");
        }
    }

    private void observeSpan(String stageCode, Runnable body) {
        if (executionTraceScope != null) {
            executionTraceScope.inSpan(stageCode, body);
        } else {
            body.run();
        }
    }

    private <T> T observeSpan(String stageCode, java.util.function.Supplier<T> body) {
        if (executionTraceScope != null) {
            return executionTraceScope.inSpan(stageCode, body);
        }
        return body.get();
    }

    private Runnable wrapAsync(Runnable task) {
        Runnable wrapped = LlmUsageScope.wrap(task);
        if (executionTraceScope != null) {
            wrapped = executionTraceScope.wrap(wrapped);
        }
        return TenantContext.wrap(wrapped);
    }

    private String startResultTabRun(CaseAnalysisSessionDocument doc, String promptNode, String targetRef) {
        if (dualWriteNodeRunFacade != null) {
            return dualWriteNodeRunFacade.startResultTab(doc, promptNode, targetRef);
        }
        return CaseAnalysisNodeRunSupport.start(doc, "RESULTS", promptNode, targetRef);
    }

    private void claimResultTabRun(String runId) {
        if (dualWriteNodeRunFacade != null) {
            dualWriteNodeRunFacade.claim(runId);
        }
    }

    private void succeedResultTabRun(CaseAnalysisSessionDocument doc, String runId, Map<String, Object> meta) {
        if (dualWriteNodeRunFacade != null) {
            dualWriteNodeRunFacade.succeed(doc, runId, meta);
            return;
        }
        CaseAnalysisNodeRunSupport.succeed(doc, runId, meta);
    }

    private void markResultTabBudgetFail(
            CaseAnalysisContext ctx,
            CaseAnalysisSessionDocument doc,
            ResultTabHandler handler,
            String runId,
            String code,
            String msg) {
        synchronized (doc) {
            failResultTabRun(doc, runId, code, msg);
            persist(doc);
        }
        String tabKey = CaseAnalysisResultVersionSupport.metaKey(handler.tab());
        ctx.getTabExecutions().put(tabKey, TabExecutionResult.failed(code, msg));
        synchronized (ctx.getTabFailures()) {
            ctx.getTabFailures().put(tabKey, msg);
        }
    }

    private void failResultTabRun(CaseAnalysisSessionDocument doc, String runId, String errorCode, String message) {
        if (dualWriteNodeRunFacade != null) {
            dualWriteNodeRunFacade.fail(doc, runId, errorCode, message);
            return;
        }
        CaseAnalysisNodeRunSupport.fail(doc, runId, errorCode, message);
    }

    private static String promptNodeForTab(CaseAnalysisResultTabEnum tab) {
        return switch (tab) {
            case JUDGMENT -> "P06";
            case LAW -> "P07";
            case OPINION -> "P08";
            case EVIDENCE -> "P09";
            case EXTEND -> "P10";
        };
    }

    /** join 后：引用净化 → 质检 → 落库 DONE */
    private void postProcessAndGuard(CaseAnalysisContext ctx) throws Exception {
        CaseAnalysisSessionDocument doc = ctx.getDoc();
        CaseGuardResult priorGuard = doc.getGuard();

        CaseAnalysisResults results = groundWithHits(ctx.getResults(), ctx);
        ctx.setResults(results);
        CaseAnalysisResults rawBeforeGuard = CaseAnalysisResultVersionSupport.copyResults(results);

        boolean noStatute = ctx.getStatuteHits() == null || ctx.getStatuteHits().isEmpty();
        boolean noCaseHits = ctx.getCaseHits() == null || ctx.getCaseHits().isEmpty();
        Map<String, ResultTabMeta> targetMeta = resolveTargetMeta(doc, ctx.getRegenTabCode());
        // P11 deterministic audit may run only after every P06-P10 tab has an explicit terminal status.
        CaseAnalysisResultVersionSupport.finalizeTabMeta(
                targetMeta,
                noCaseHits,
                noStatute && noCaseHits,
                ctx.getTabFailures(),
                ctx.getRegenTabCode(),
                ctx.getTabExecutions(),
                ctx.getResults());
        // 空法规/类案的 emptyHint、sourceIds 回填发生在 worker 打分之后。
        // 超时未 scoreResultTab 的 P06/P07 会变成 FINAL=0；这里按收口后的成果重打 LOCAL。
        scoreResultTabsAfterFinalize(ctx);
        CaseGuardResult guard = runQualityGuard(ctx, results, rawBeforeGuard);
        // BLOCKED 是可落库终态，律师按 rerunPlan 定向重跑；不再把 BLOCK 伪装成通过或整次抛掉。
        // 上游修复必须在会话落库 DONE 之后再异步启动，否则会与仍在 RUNNING 的成果任务抢写 nodeRuns。

        CaseAnalysisResultVersionSupport.applyGuardTabOutcomes(targetMeta, guard);
        // §9.1：读取质量报告 →（gates 已在 runQualityGuard）→ 合并失败 Tab → 可选审阅 → 修复计划 → publishable
        if (p11SafetyGate != null) {
            observeSpan(ExecutionSpanCatalog.READ_UPSTREAM_REPORTS, () -> {
                p11SafetyGate.mergeFailedResultTabStatuses(guard, targetMeta);
            });
            var reports = observeSpan(ExecutionSpanCatalog.READ_UPSTREAM_REPORTS, () -> p11SafetyGate.readUpstreamReports(doc));
            observeSpan(ExecutionSpanCatalog.FINALIZE_PUBLISH, () -> p11SafetyGate.finalizePublish(
                    doc,
                    reports,
                    P11SafetyGate.resolveDeadlineStatus(doc),
                    guard,
                    targetMeta));
        }
        if (closureProperties.isResultRevisionEnabled()) {
            CaseAnalysisResultVersionSupport.projectTabRevisions(
                    targetMeta, doc.getRetrievalRunId(), doc.getResultVersion() == null ? 1 : doc.getResultVersion());
            CaseAnalysisResultVersionSupport.persistTabRevisions(
                    doc,
                    rawBeforeGuard,
                    results,
                    targetMeta,
                    guard,
                    doc.getRetrievalRunId(),
                    doc.getResultVersion() == null ? 1 : doc.getResultVersion());
        }
        writeStagingResults(doc, ctx);

        PromoteDecision decision = resolvePromoteDecision(doc, ctx.getRegenTabCode());
        if (decision == PromoteDecision.WAIT) {
            throw new IllegalStateException("成果 Tab 未全部达终态");
        }

        if (decision == PromoteDecision.KEEP_OLD) {
            doc.setGuard(priorGuard);
        } else {
            doc.setGuard(guard);
            support.bindResultsRevs(doc, ctx.getRetrievalRunId());
        }

        doc.setStep(CaseAnalysisStepEnum.RESULT.getCode());
        doc.setStatus(CaseAnalysisStatusEnum.DONE.getCode());
        doc.setErrorMessage(null);
        LegacySessionSupport.annotateIfLegacy(doc, guard);
        // §9.1-4：可选语义审阅（异步，不阻断、不触发 repair）先于修复任务创建
        scheduleAdvisoryReview(ctx);
        var repairDecision = upstreamRepairPolicy.decide(
                doc, guard, doc.getKnowledgeGraph(), doc.getUpstreamRepairAttemptedKeys());
        if (!repairDecision.automatic()) {
            doc.setExecutionStatus(CaseAnalysisRepairJobService.EXEC_TERMINAL);
        }
        persist(doc);
        CaseAnalysisStepTransitionLog.logResultsCompleted(
                doc.getSessionId(), doc.getResults(), doc.getGuard(), ctx.getRegenTabCode());
        usageSummary.finalizeAndLog(
                doc.getSessionId(),
                doc.getAttachmentIds(),
                ctx.getRegenTabCode() != null);
        // 未 publishable 时仍可定向修复；发布阻断由 publishable 字段表达（OBSERVE 不强制 BLOCK）
        // 全局预算已进入 260s+ 阶梯时禁止自动 repair，避免把 DONE 拖回 RUNNING 且耗尽余量
        boolean budgetBlocksAutoRepair = false;
        if (ctx.getAnalysisRunBudget() != null) {
            var st = ctx.getAnalysisRunBudget().status();
            budgetBlocksAutoRepair = st == com.moonligh.caseanalysis.domain.caseanalysis.enums.AnalysisDeadlineStatus.NO_NEW_LONG_TASK_260S
                    || st == com.moonligh.caseanalysis.domain.caseanalysis.enums.AnalysisDeadlineStatus.FINALIZE_ONLY_280S
                    || st == com.moonligh.caseanalysis.domain.caseanalysis.enums.AnalysisDeadlineStatus.TIMEOUT_300S;
        }
        if (repairDecision.automatic()
                && !budgetBlocksAutoRepair
                && !StringUtils.hasText(doc.getActiveRepairJobId())
                && closureProperties.isRepairJobEnabled()) {
            String auditRevisionId = guard == null ? null : guard.getAuditRevisionId();
            upstreamRepairWorker.repair(
                    doc.getSessionId(),
                    repairDecision.factKey(),
                    repairDecision.targetTabs(),
                    auditRevisionId,
                    null,
                    null,
                    1);
        } else if (repairDecision.automatic() && budgetBlocksAutoRepair) {
            CaseAnalysisInvocationLog.stageWithSession(
                    doc.getSessionId(),
                    "④法律意见",
                    "跳过自动repair",
                    "deadline=" + (ctx.getAnalysisRunBudget() == null ? "" : ctx.getAnalysisRunBudget().status()));
            doc.setExecutionStatus(CaseAnalysisRepairJobService.EXEC_TERMINAL);
            persist(doc);
        }
    }

    private void scheduleAdvisoryReview(CaseAnalysisContext ctx) {
        if (p11AdvisoryReview == null || p11SafetyProperties == null
                || !p11SafetyProperties.isAdvisoryReviewEnabled()) {
            return;
        }
        try {
            var org = ctx.getDoc() == null ? null : ctx.getDoc().getOrganize();
            var compiled = contextCompiler.compileP11(ctx, ctx.getResults());
            p11AdvisoryReview.reviewAsync(
                    ctx.getDoc().getSessionId(),
                    compiled.getPayloadJson(),
                    org == null ? null : org.getCauseCode(),
                    org == null ? null : org.getCauseOfAction());
        } catch (Exception e) {
            // 异步审阅失败不影响主链
        }
    }

    private CaseGuardResult runQualityGuard(
            CaseAnalysisContext ctx, CaseAnalysisResults results, CaseAnalysisResults rawBeforeGuard) throws Exception {
        CaseAnalysisSessionDocument doc = ctx.getDoc();
        String runId = startP11Run(doc);
        persist(doc);
        try {
            attachFactEvidence(doc, runId, "P11");
            registerRetrievalTrace(doc, runId, ctx);
            var org = doc.getOrganize();
            // P11 must audit the same canonical structure that will be published;
            // otherwise it reports stale model-provided totals that are already
            // deterministically rebuilt after the join.
            resultStructureCanonicalizer.canonicalize(results);
            var compiledP11 = contextCompiler.compileP11(ctx, results);
            CaseAnalysisNodeRunSupport.mergeMeta(doc, runId, Map.of(
                    "contextManifest",
                    compiledP11.getManifest() == null ? Map.of() : compiledP11.getManifest()));
            int attempts = 0;
            int empty = 0;
            CaseGuardResult guard = null;
            String guardMode = "MODEL";
            boolean safetyOnly = p11SafetyGate != null && p11SafetyGate.useSafetyGateOnly();
            if (safetyOnly) {
                guard = p11SafetyGate.seed();
                guardMode = P11SafetyGate.MODE;
            }
            while (!safetyOnly && attempts < 2 && guard == null) {
                attempts++;
                try {
                    String guardRaw = qualityGuardAgent.run(
                            compiledP11.getPayloadJson(),
                            org == null ? null : org.getCauseCode(),
                            org == null ? null : org.getCauseOfAction());
                    String guardJson = jsonGate.parseAndValidate(
                            "P11",
                            guardRaw,
                            promptCatalog.outputSchema(
                                    "P11",
                                    org == null ? null : org.getCauseCode(),
                                    org == null ? null : org.getCauseOfAction()));
                    guard = objectMapper.readValue(guardJson, CaseGuardResult.class);
                    guardMode = attempts == 1 ? "MODEL" : "MODEL_RETRY";
                } catch (Exception e) {
                    P11GuardAttempt.Decision decision = P11GuardAttempt.onTransport(e, attempts);
                    if (decision.resultFail()) {
                        throw e;
                    }
                    empty++;
                    if (decision.fallback()) {
                        guard = DeterministicQualityAudit.emptySeed();
                        guardMode = P11GuardAttempt.FALLBACK_MODE;
                    }
                }
            }
            if (guard == null) {
                guard = DeterministicQualityAudit.emptySeed();
                guardMode = P11GuardAttempt.FALLBACK_MODE;
            }
            if (P11GuardAttempt.FALLBACK_MODE.equals(guardMode) && recoveryRecorder != null) {
                recoveryRecorder.record(
                        doc,
                        "P11",
                        doc.getRetrievalRunId(),
                        "MODEL_OUTPUT",
                        "P11_GUARD_EMPTY",
                        List.of(com.moonligh.caseanalysis.domain.caseanalysis.model.RecoveryRecord.RecoveryAttempt.of("ORIGINAL", "FAILED"),
                                com.moonligh.caseanalysis.domain.caseanalysis.model.RecoveryRecord.RecoveryAttempt.of("RULE_RECOVERY", "SUCCESS")),
                        com.moonligh.caseanalysis.service.caseanalysis.retrieval.RecoveryRecorder.RULE_BASED_OK,
                        "P11 模型守卫不可用，已使用确定性审计种子");
            }
            boolean immutableProjection = isProjectionManaged(doc);
            results = groundWithHits(guardResultMerger.merge(results, guard, immutableProjection), ctx);
            if (p11SafetyGate != null) {
                CaseGuardResult seed = guard;
                CaseAnalysisResults auditedResults = results;
                guard = observeSpan(
                        ExecutionSpanCatalog.DETERMINISTIC_AUDIT,
                        () -> p11SafetyGate.applyDeterministicAudit(
                                doc, auditedResults, resolveTargetMeta(doc, ctx.getRegenTabCode()), seed));
            }
            String auditRevisionId = (StringUtils.hasText(doc.getRetrievalRunId()) ? doc.getRetrievalRunId() : "no-retrieval")
                    + ":v" + (doc.getResultVersion() == null ? 0 : doc.getResultVersion()) + ":P11@" + runId;
            guard.setAuditRevisionId(auditRevisionId);
            syncEvidenceSnapshot(ctx);
            List<String> snapshotViolations = ResultEvidenceBinder.bind(
                    results,
                    doc.getEvidenceSnapshot(),
                    ctx.getStatuteHits(),
                    ctx.getCaseHits(),
                    doc.getAuthorityRefs(),
                    doc.getSessionId(),
                    String.valueOf(doc.getIssueRevision()),
                    immutableProjection);
            for (String violation : snapshotViolations) {
                String fieldPath = RepairTargetResolver.fieldPathFromViolation(violation);
                String module = RepairTargetResolver.moduleFromFieldPath(fieldPath);
                String node = RepairTargetResolver.pathToNode(fieldPath);
                P11GuardStatus.addBlock(
                        guard,
                        "SNAPSHOT_REFERENCE_UNRESOLVED",
                        fieldPath,
                        module,
                        violation,
                        StringUtils.hasText(node)
                                ? ("剔除或重跑 " + node + " 中越界引用，并使用当前 EvidenceSnapshot")
                                : "仅重跑包含该引用的成果 Tab，并使用当前 EvidenceSnapshot");
            }
            sourceIdBackfiller.backfill(
                    results,
                    doc.getOrganize(),
                    guard,
                    ctx.getStatuteHits(),
                    ctx.getCaseHits(),
                    doc.getEvidenceSnapshot(),
                    doc);
            toolEvidenceConsistencyGate.enforce(doc, ctx, results, guard);
            evidenceAttachmentGate.enforce(results, doc.getSync(), guard);
            attachmentCoverageGate.enforce(doc.getSync(), results, guard);
            evidenceBlockCanonicalizer.canonicalize(results);
            resultStructureCanonicalizer.canonicalize(results);
            disclaimerAndWordingGate.enforce(results, guard);
            lockedFactsConsistencyGate.enforce(results, LockedFactsView.from(doc.getOrganize()), doc.getOrganize(), guard);
            if (!immutableProjection) {
                citationExactHitGate.enforce(results, ctx.getStatuteHits(), ctx.getCaseHits(), guard);
            }
            minimumDeliverableGate.enforce(
                    results, doc.getOrganize(), ctx.getStatuteHits(), doc.getDisputes(), guard, immutableProjection);
            resultStructureCanonicalizer.canonicalize(results);
            partyNameConsistencyGate.enforce(results, doc.getOrganize(), guard, doc);
            PaymentPlanConsistencyGate.Projection projection =
                    paymentPlanConsistencyGate.enforce(doc.getDisputes(), doc.getOrganize());
            if (PaymentPlanConsistencyGate.shouldPatchStaleProjection(projection, doc.getDisputes())) {
                addFactProjectionStalePatch(guard);
            }
            if (PaymentPhaseLedger.hasIncompletePlan(doc.getSync(), doc.getOrganize())) {
                P11GuardStatus.addBlock(
                        guard,
                        "P03_PAYMENT_PHASE_INCOMPLETE",
                        "organize.paymentPhases",
                        "P03",
                        "付款计划缺期或缺少比例/金额、触发条件、成就状态、证据来源、逐期争议",
                        "先重跑 P03 修复付款计划，再重跑 P06-P10");
            }
            guardIssueNormalizer.normalize(guard);
            guardIssueNormalizer.tuneOrganizeCompleteness(guard, doc.getOrganize());
            guardIssueNormalizer.dropStaleRetrievalIssues(guard, results);
            guardIssueNormalizer.dropStaleStructureCountIssues(guard, results);
            guardIssueNormalizer.dropStalePaymentConclusionIssues(guard, results, doc.getOrganize());
            P11IssueDeduplicator.normalize(guard);
            P11GuardStatus.apply(guard);
            guard.setPurifiedResults(results);
            ctx.setResults(results);
            ctx.setGuard(guard);
            // Map.of 拒绝 null；P11 守卫字段偶发未置位时会变成无 message 的 NPE → 会话「未知错误」。
            Map<String, Object> p11Meta = new LinkedHashMap<>();
            p11Meta.put("passed", Boolean.TRUE.equals(guard.getPassed()));
            p11Meta.put("status", guard.getStatus() == null ? "" : guard.getStatus());
            p11Meta.put("auditRevisionId", auditRevisionId == null ? "" : auditRevisionId);
            p11Meta.put("guardAttempts", attempts);
            p11Meta.put("guardMode", guardMode == null ? "" : guardMode);
            p11Meta.put("guardEmptyResponses", empty);
            p11Meta.put("resultsRegenerated", false);
            CaseAnalysisNodeRunSupport.succeed(doc, runId, p11Meta);
            scoreP11(ctx, runId);
            if (finalNodeQualityReconciler != null) {
                String analysisRunId = ctx.getAnalysisRunBudget() == null
                        ? runId
                        : ctx.getAnalysisRunBudget().runId();
                if (!StringUtils.hasText(analysisRunId)) {
                    analysisRunId = doc.getSessionId();
                }
                List<com.moonligh.caseanalysis.domain.caseanalysis.model.NodeQualityReport> finals =
                        finalNodeQualityReconciler.reconcile(doc, guard, analysisRunId);
                // 上游 final <85 → guard BLOCK，消除「质量失败但 passed=true」
                finalNodeQualityReconciler.applyQualityFailuresToGuard(guard, finals);
            }
            return guard;
        } catch (Exception e) {
            CaseAnalysisNodeRunSupport.fail(doc, runId, "GUARD_FAILED", safeExceptionMessage(e));
            persist(doc);
            throw e;
        }
    }

    private void scoreResultTab(
            CaseAnalysisContext ctx,
            CaseAnalysisResultTabEnum tab,
            String stepRunId,
            boolean recovered) {
        if (nodeQualityEvaluationService == null || tab == null || !StringUtils.hasText(stepRunId)) {
            return;
        }
        String node = promptNodeForTab(tab);
        boolean failed = ctx.getTabFailures() != null
                && ctx.getTabFailures().containsKey(CaseAnalysisResultVersionSupport.metaKey(tab));
        var quality = resultQualityContext(ctx, tab, node, stepRunId, recovered, recovered && failed);
        // 已有实体内容或合法空成果：超时/fallback 不得把可审计 Tab 封到 84。
        if (quality.isResultLegitimateEmpty() || quality.getResultContentItems() > 0) {
            quality.setDegraded(false);
            quality.setStructuralIncomplete(false);
        }
        nodeQualityEvaluationService.evaluateAndPersist(quality);
    }

    private void scoreResultTabsAfterFinalize(CaseAnalysisContext ctx) {
        if (nodeQualityEvaluationService == null || ctx == null || ctx.getDoc() == null) {
            return;
        }
        for (CaseAnalysisResultTabEnum tab : CaseAnalysisResultTabEnum.values()) {
            String node = promptNodeForTab(tab);
            String runId = latestTabRunId(ctx.getDoc(), node);
            if (!StringUtils.hasText(runId)) {
                continue;
            }
            String tabKey = CaseAnalysisResultVersionSupport.metaKey(tab);
            boolean failed = ctx.getTabFailures() != null && ctx.getTabFailures().containsKey(tabKey);
            scoreResultTab(ctx, tab, runId, failed);
        }
    }

    private static String latestTabRunId(CaseAnalysisSessionDocument doc, String promptNode) {
        if (doc == null || doc.getNodeRuns() == null || !StringUtils.hasText(promptNode)) {
            return "";
        }
        return doc.getNodeRuns().stream()
                .filter(run -> run != null && promptNode.equals(run.getPromptNode()))
                .reduce((first, second) -> second)
                .map(run -> run.getRunId())
                .orElse("");
    }

    private com.moonligh.caseanalysis.domain.caseanalysis.model.NodeQualityContext resultQualityContext(
            CaseAnalysisContext ctx, CaseAnalysisResultTabEnum tab, String node, String stepRunId,
            boolean degraded, boolean structuralIncomplete) {
        CaseAnalysisResults results = ctx.getResults();
        List<String> sourceIds = new ArrayList<>();
        int content = 0;
        int actions = 0;
        String text = "";
        boolean legitimateEmpty = false;
        if (results != null) {
            switch (tab) {
                case JUDGMENT -> {
                    var b = results.getJudgment();
                    content = size(b == null ? null : b.getSupportingFactors()) + size(b == null ? null : b.getUnfavorableFactors())
                            + size(b == null ? null : b.getSimilarCases())
                            + size(b == null ? null : b.getConclusionScopes());
                    actions = size(b == null ? null : b.getSupportingFactors()) + size(b == null ? null : b.getUnfavorableFactors())
                            + size(b == null ? null : b.getConclusionScopes());
                    sourceIds = b == null ? List.of() : mergeIds(b.getSourceIds(), b.getSourceRefs());
                    text = b == null ? "" : join(b.getNote(), b.getDataGaps(), b.getSampleScope(), b.getConclusionScopes());
                    legitimateEmpty = b != null && content == 0
                            && (StringUtils.hasText(b.getDataGaps()) || StringUtils.hasText(b.getNote()));
                }
                case LAW -> {
                    var b = results.getLawApply();
                    content = size(b == null ? null : b.getStatutes()) + size(b == null ? null : b.getCases());
                    actions = content;
                    sourceIds = b == null ? List.of() : mergeIds(b.getSourceIds(), b.getSourceRefs());
                    text = b == null ? "" : join(b.getEmptyHint(),
                            String.valueOf(b.getStatutes()), String.valueOf(b.getCases()));
                    legitimateEmpty = b != null && StringUtils.hasText(b.getEmptyHint());
                }
                case OPINION -> {
                    var b = results.getOpinion();
                    content = size(b == null ? null : b.getSections());
                    actions = content;
                    sourceIds = b == null ? List.of() : mergeIds(b.getSourceIds(), b.getSourceRefs());
                    text = b == null ? "" : join(b.getTitle(), String.valueOf(b.getSections()));
                }
                case EVIDENCE -> {
                    var b = results.getEvidence();
                    content = size(b == null ? null : b.getExisting()) + size(b == null ? null : b.getToCollect());
                    actions = size(b == null ? null : b.getToCollect());
                    sourceIds = b == null ? List.of() : mergeIds(b.getSourceIds(), b.getSourceRefs());
                    text = b == null ? "" : String.valueOf(b.getToCollect());
                }
                case EXTEND -> {
                    var b = results.getExtend();
                    content = size(b == null ? null : b.getItems()) + size(b == null ? null : b.getQuestions());
                    actions = size(b == null ? null : b.getItems());
                    sourceIds = b == null ? List.of() : mergeIds(b.getSourceIds(), b.getSourceRefs());
                    text = b == null ? "" : String.valueOf(b.getItems());
                }
            }
        }
        int disputes = ctx.getDoc() == null || ctx.getDoc().getDisputes() == null ? 0 : ctx.getDoc().getDisputes().size();
        int coverage = content == 0 ? 0 : (disputes == 0 ? 1 : Math.min(content, disputes));
        boolean boundary = containsBoundary(text)
                || (tab == CaseAnalysisResultTabEnum.EVIDENCE && actions > 0);
        return com.moonligh.caseanalysis.domain.caseanalysis.model.NodeQualityContext.builder()
                .sessionId(ctx.getSessionId()).nodeCode(node).stepRunId(stepRunId)
                .runId(ctx.getDoc() == null ? ctx.getSessionId() : ctx.getDoc().getSessionId()).doc(ctx.getDoc())
                .degraded(degraded).structuralIncomplete(structuralIncomplete)
                .resultContentItems(content).resultSourceIds(sourceIds.size()).resultIssueCoverage(coverage)
                .resultActionItems(actions).resultBoundaryPresent(boundary).resultLegitimateEmpty(legitimateEmpty).build();
    }

    private static int size(List<?> list) { return list == null ? 0 : list.size(); }
    private static List<String> safeIds(List<String> values) {
        return values == null ? List.of() : values.stream().filter(StringUtils::hasText).distinct().toList();
    }
    private static List<String> mergeIds(List<String> sourceIds, List<SourceRef> refs) {
        List<String> ids = new ArrayList<>(safeIds(sourceIds));
        if (refs != null) {
            for (SourceRef ref : refs) {
                if (ref == null) {
                    continue;
                }
                if (StringUtils.hasText(ref.refId())) {
                    ids.add(ref.refId());
                } else if (StringUtils.hasText(ref.factId())) {
                    ids.add(ref.factId());
                } else if (StringUtils.hasText(ref.attachmentId())) {
                    ids.add(ref.attachmentId());
                }
            }
        }
        return ids.stream().filter(StringUtils::hasText).distinct().toList();
    }
    private static String join(Object... values) {
        StringBuilder out = new StringBuilder();
        for (Object value : values) if (value != null) out.append(value).append(' ');
        return out.toString();
    }
    private static boolean containsBoundary(String text) {
        if (!StringUtils.hasText(text)) return false;
        return text.contains("待核") || text.contains("风险") || text.contains("不确定") || text.contains("可能")
                || text.contains("建议") || text.contains("缺口");
    }

    private void scoreP11(CaseAnalysisContext ctx, String stepRunId) {
        if (nodeQualityEvaluationService == null || ctx == null || !StringUtils.hasText(stepRunId)) {
            return;
        }
        List<com.moonligh.caseanalysis.domain.caseanalysis.model.NodeQualityReport> upstream = List.of();
        if (p11SafetyGate != null && ctx.getDoc() != null) {
            upstream = p11SafetyGate.readUpstreamReports(ctx.getDoc());
        }
        nodeQualityEvaluationService.evaluateAndPersist(
                com.moonligh.caseanalysis.domain.caseanalysis.model.NodeQualityContext.builder()
                        .sessionId(ctx.getSessionId())
                        .nodeCode("P11")
                        .stepRunId(stepRunId)
                        .runId(ctx.getDoc() == null ? ctx.getSessionId() : ctx.getDoc().getSessionId())
                        .doc(ctx.getDoc())
                        .upstreamReports(upstream)
                        .build());
        if (ctx.getAnalysisRunBudget() != null) {
            CaseAnalysisNodeRunSupport.bindBudget(ctx.getDoc(), stepRunId, ctx.getAnalysisRunBudget());
            com.moonligh.caseanalysis.service.caseanalysis.quality.QualitySloBridge.applyTimeoutIfNeeded(
                    ctx.getDoc(), ctx.getAnalysisRunBudget());
        }
    }

    private void syncEvidenceSnapshot(CaseAnalysisContext ctx) {
        if (evidenceSnapshotProjector == null) {
            return;
        }
        CaseAnalysisSessionDocument doc = ctx.getDoc();
        List<DocumentPanelItem> statuteHits = doc.getStatuteHits() != null && !doc.getStatuteHits().isEmpty()
                ? doc.getStatuteHits()
                : ctx.getStatuteHits();
        List<DocumentPanelItem> caseHits = doc.getCaseHits() != null && !doc.getCaseHits().isEmpty()
                ? doc.getCaseHits()
                : ctx.getCaseHits();
        evidenceSnapshotProjector.refresh(doc, statuteHits, caseHits, true);
    }

    private static void addFactProjectionStalePatch(CaseGuardResult guard) {
        if (guard == null) {
            return;
        }
        if (guard.getIssueItems() == null) {
            guard.setIssueItems(new ArrayList<>());
        }
        boolean exists = guard.getIssueItems().stream()
                .anyMatch(issue -> issue != null && "FACT_PROJECTION_STALE".equals(issue.getCode()));
        if (exists) {
            return;
        }
        String message = "争议焦点改写后仍残留「分四期的具体金额」未提供表述，与 P03 付款账本矛盾";
        CaseGuardIssue issue = new CaseGuardIssue(
                "FACT_PROJECTION_STALE", "PATCH", "disputes", message);
        issue.setModule("dispute");
        issue.setReRunHint("请重跑 P04，按 paymentLedgerSummary 改写争点事实");
        guard.getIssueItems().add(issue);
        if (guard.getIssues() == null) {
            guard.setIssues(new ArrayList<>());
        }
        if (!guard.getIssues().contains(message)) {
            guard.getIssues().add(message);
        }
    }

    private void persistFirstRunFailure(
            CaseAnalysisSessionDocument doc, Integer regenTabCode, String message) {
        Map<String, ResultTabMeta> targetMeta = resolveTargetMeta(doc, regenTabCode);
        // 收口/P11 失败并不等于五个生成 Tab 都发生技术失败。先根据真实 node run
        // 投影各 Tab 的状态，只有实际失败的 Tab 才标 FAILED_TECHNICAL。
        projectNodeRunOutcomes(targetMeta, doc, regenTabCode, message);
        persist(doc);
    }

    private static void projectNodeRunOutcomes(
            Map<String, ResultTabMeta> meta,
            CaseAnalysisSessionDocument doc,
            Integer regenTabCode,
            String terminalError) {
        if (meta == null) return;
        List<String> keys = regenTabCode == null
                ? CaseAnalysisResultVersionSupport.TAB_KEYS
                : List.of(CaseAnalysisResultVersionSupport.metaKey(
                        CaseAnalysisResultTabEnum.getByCode(regenTabCode)));
        for (String key : keys) {
            if (key == null) continue;
            ResultTabMeta tab = meta.computeIfAbsent(key, unused -> new ResultTabMeta());
            String prompt = switch (key) {
                case "judgment" -> "P06";
                case "lawApply" -> "P07";
                case "opinion" -> "P08";
                case "evidence" -> "P09";
                case "extend" -> "P10";
                default -> "";
            };
            var run = doc.getNodeRuns() == null ? null : doc.getNodeRuns().stream()
                    .filter(candidate -> prompt.equals(candidate.getPromptNode()))
                    .reduce((first, second) -> second)
                    .orElse(null);
            if (run != null && "FAILED".equals(run.getStatus())) {
                tab.setStatus(CaseAnalysisResultVersionSupport.STATUS_FAILED_TECHNICAL);
                tab.setErrorMessage(run.getErrorCode() + ": " + run.getErrorMessage());
            } else if (run != null && "SUCCEEDED".equals(run.getStatus())) {
                // 内容已生成但 P11 失败时，保留可读的已完成终态，避免前端误报技术失败。
                tab.setStatus(CaseAnalysisResultVersionSupport.STATUS_COMPLETED);
                tab.setGeneratedAt(run.getFinishedAt());
            } else {
                tab.setStatus(CaseAnalysisResultVersionSupport.STATUS_FAILED_TECHNICAL);
                tab.setErrorMessage("RESULT_FINALIZATION_FAILED: "
                        + (terminalError == null ? "成果收口失败" : terminalError));
            }
        }
    }

    private void finishKeepOldAfterFailure(
            CaseAnalysisContext ctx, CaseGuardResult priorGuard, Exception e) {
        CaseAnalysisSessionDocument doc = ctx.getDoc();
        Map<String, ResultTabMeta> targetMeta = resolveTargetMeta(doc, ctx.getRegenTabCode());
        markGuardFailureMeta(targetMeta, ctx.getRegenTabCode(), e.getMessage());

        PromoteDecision decision = resolvePromoteDecision(doc, ctx.getRegenTabCode());
        if (decision == PromoteDecision.WAIT) {
            throw new IllegalStateException("成果 Tab 未全部达终态");
        }

        doc.setGuard(priorGuard);
        doc.setStep(CaseAnalysisStepEnum.RESULT.getCode());
        doc.setStatus(CaseAnalysisStatusEnum.DONE.getCode());
        doc.setErrorMessage(null);
        persist(doc);
        CaseAnalysisStepTransitionLog.logResultsCompleted(
                doc.getSessionId(), doc.getResults(), doc.getGuard(), ctx.getRegenTabCode());
        usageSummary.finalizeAndLog(
                doc.getSessionId(),
                doc.getAttachmentIds(),
                ctx.getRegenTabCode() != null);
    }

    private static boolean canKeepOldOnFailure(CaseAnalysisSessionDocument doc, Integer regenTabCode) {
        if (doc.getPendingResultVersion() != null) {
            return true;
        }
        return regenTabCode != null && doc.getResults() != null;
    }

    private static void markGuardFailureMeta(
            Map<String, ResultTabMeta> meta, Integer regenTabCode, String message) {
        if (meta == null) {
            return;
        }
        String msg = message == null ? "质检失败" : message;
        List<String> keys = regenTabCode == null
                ? CaseAnalysisResultVersionSupport.TAB_KEYS
                : List.of(CaseAnalysisResultVersionSupport.metaKey(
                        CaseAnalysisResultTabEnum.getByCode(regenTabCode)));
        for (String key : keys) {
            if (key == null) {
                continue;
            }
            ResultTabMeta m = meta.computeIfAbsent(key, k -> new ResultTabMeta());
            if (CaseAnalysisResultVersionSupport.STATUS_COMPLETED.equals(m.getStatus())
                    || CaseAnalysisResultVersionSupport.STATUS_BLOCKED.equals(m.getStatus())) {
                continue;
            }
            m.setStatus(CaseAnalysisResultVersionSupport.STATUS_FAILED_TECHNICAL);
            m.setErrorMessage(msg);
        }
    }

    /** 引用净化后用检索命中回填，并强制裁剪至命中集；回填后再次 scrub 正文案号。 */
    private CaseAnalysisResults groundWithHits(CaseAnalysisResults results, CaseAnalysisContext ctx) {
        CaseAnalysisSessionDocument doc = ctx == null ? null : ctx.getDoc();
        if (isProjectionManaged(doc)) {
            // Task5 deterministic projection is authoritative. Post-processing may
            // validate it, but must not append retrieval cards or re-derive outcomes.
            return results;
        }
        CaseAnalysisResults purified =
                citationGate.purify(results, ctx.getStatuteHits(), ctx.getCaseHits());
        support.fillLawApplyFromHits(purified, ctx.getStatuteHits(), ctx.getCaseHits());
        support.fillJudgmentSimilarCases(purified, ctx.getCaseHits());
        citationExactHitGate.trimToHits(purified, ctx.getStatuteHits(), ctx.getCaseHits());
        // fillJudgmentSimilarCases 会从命中卡片带回 opinion 全文，其中常夹带关联案号；
        // 必须在 join 后再次 scrub，否则 Tab 门禁净化会被回填冲掉。
        ResultEvidenceBinder.scrubUnverifiedCaseNumbers(purified, ctx.getCaseHits());
        return purified;
    }

    private static boolean isProjectionManaged(CaseAnalysisSessionDocument doc) {
        return doc != null && (
                (doc.getIssueRevision() != null
                        && String.valueOf(doc.getIssueRevision()).equals(doc.getResultProjectionRevision()))
                || (doc.getResultProjectionCompletedTabs() != null
                        && !doc.getResultProjectionCompletedTabs().isEmpty())
                || (doc.getResultProjectionFailures() != null
                        && !doc.getResultProjectionFailures().isEmpty()));
    }

    private static Map<String, ResultTabMeta> resolveTargetMeta(
            CaseAnalysisSessionDocument doc, Integer regenTabCode) {
        if (doc.getPendingResultVersion() != null) {
            return doc.getPendingResultsMeta();
        }
        if (regenTabCode != null && doc.getPendingResultsMeta() != null && !doc.getPendingResultsMeta().isEmpty()) {
            return doc.getPendingResultsMeta();
        }
        return doc.getResultsMeta();
    }

    private static void writeStagingResults(CaseAnalysisSessionDocument doc, CaseAnalysisContext ctx) {
        CaseAnalysisResults results = ctx.getResults();
        if (doc.getPendingResultVersion() != null) {
            doc.setPendingResults(results);
            return;
        }
        if (ctx.getRegenTabCode() != null && doc.getPendingResults() != null) {
            doc.setPendingResults(results);
            return;
        }
        doc.setResults(results);
    }

    private PromoteDecision resolvePromoteDecision(CaseAnalysisSessionDocument doc, Integer regenTabCode) {
        if (regenTabCode != null) {
            String tabKey = CaseAnalysisResultVersionSupport.metaKey(
                    CaseAnalysisResultTabEnum.getByCode(regenTabCode));
            if (dualWriteResultVersionFacade != null) {
                return dualWriteResultVersionFacade.applySingleTab(doc, tabKey);
            }
            return CaseAnalysisResultVersionSupport.applySingleTab(doc, tabKey);
        }
        if (dualWriteResultVersionFacade != null) {
            return dualWriteResultVersionFacade.evaluateAndApply(doc);
        }
        return CaseAnalysisResultVersionSupport.evaluateAndApply(doc);
    }

    /** Map.of/NPE 等无 message 异常时保留类型，避免会话只剩「未知错误」。 */
    public static String safeExceptionMessage(Throwable e) {
        if (e == null) {
            return "未知错误";
        }
        String msg = e.getMessage();
        if (msg != null && !msg.isBlank()) {
            return msg;
        }
        Throwable cause = e.getCause();
        if (cause != null && cause.getMessage() != null && !cause.getMessage().isBlank()) {
            return e.getClass().getSimpleName() + ": " + cause.getMessage();
        }
        return e.getClass().getName();
    }
}
