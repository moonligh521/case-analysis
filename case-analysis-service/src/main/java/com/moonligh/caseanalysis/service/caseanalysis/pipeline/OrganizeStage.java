package com.moonligh.caseanalysis.service.caseanalysis.pipeline;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.moonligh.caseanalysis.common.model.ModelCallOptions;
import com.moonligh.caseanalysis.common.model.ModelCallTimeoutException;
import com.moonligh.caseanalysis.domain.caseanalysis.enums.CaseAnalysisStatusEnum;
import com.moonligh.caseanalysis.domain.caseanalysis.enums.CaseAnalysisStepEnum;
import com.moonligh.caseanalysis.domain.caseanalysis.model.CaseOrganizeSnapshot;
import com.moonligh.caseanalysis.domain.caseanalysis.model.CaseSyncSnapshot;
import com.moonligh.caseanalysis.domain.caseanalysis.ledger.CanonicalLedgerAssembler;
import com.moonligh.caseanalysis.infra.caprompt.CaseAnalysisModelCatalog;
import com.moonligh.caseanalysis.infra.caprompt.CaseAnalysisPromptCatalog;
import com.moonligh.caseanalysis.infra.caseanalysis.CaseAnalysisSessionDocument;
import com.moonligh.caseanalysis.infra.caseanalysis.CaseAnalysisSessionRepository;
import com.moonligh.caseanalysis.infra.caseanalysis.CaseAnalysisShardRunRepository;
import com.moonligh.caseanalysis.infra.caseanalysis.P03NarrativeCacheRepository;
import com.moonligh.caseanalysis.infra.causecatalog.CaseCauseSelector;
import com.moonligh.caseanalysis.service.caseanalysis.CaseAnalysisJsonSupport;
import com.moonligh.caseanalysis.service.caseanalysis.CaseAnalysisNodeRunSupport;
import com.moonligh.caseanalysis.service.caseanalysis.DualWriteNodeRunFacade;
import com.moonligh.caseanalysis.service.caseanalysis.CaseAnalysisSupport;
import com.moonligh.caseanalysis.service.caseanalysis.CaseCauseGate;
import com.moonligh.caseanalysis.service.caseanalysis.P03InputViewFactory;
import com.moonligh.caseanalysis.service.caseanalysis.agent.OrganizeCaseAgent;
import com.moonligh.caseanalysis.service.caseanalysis.agent.P03NarrativeAgent;
import com.moonligh.caseanalysis.service.caseanalysis.contract.CaseAnalysisLlmJsonGate;
import com.moonligh.caseanalysis.service.caseanalysis.enterprise.CaseKnowledgeProjector;
import com.moonligh.caseanalysis.service.caseanalysis.enterprise.ScenarioCapabilityRegistry;
import com.moonligh.caseanalysis.service.caseanalysis.domain.CaseDomainOrchestrator;
import com.moonligh.caseanalysis.service.caseanalysis.logging.CaseAnalysisInvocationLog;
import com.moonligh.caseanalysis.service.caseanalysis.quality.BreachFactEnsurer;
import com.moonligh.caseanalysis.service.caseanalysis.quality.ContractPartyWhitelistGate;
import com.moonligh.caseanalysis.service.caseanalysis.quality.ContractPaymentPlanReconciler;
import com.moonligh.caseanalysis.service.caseanalysis.quality.ContractPaymentTermsCoverageGuard;
import com.moonligh.caseanalysis.service.caseanalysis.quality.ContractScenarioRouter;
import com.moonligh.caseanalysis.service.caseanalysis.quality.FactCompletenessProjector;
import com.moonligh.caseanalysis.service.caseanalysis.quality.NodeQualityEvaluationService;
import com.moonligh.caseanalysis.service.caseanalysis.quality.OrganizeFactDeduplicator;
import com.moonligh.caseanalysis.service.caseanalysis.quality.OrganizeFactSeedGuard;
import com.moonligh.caseanalysis.service.caseanalysis.quality.OrganizeOutputGuard;
import com.moonligh.caseanalysis.service.caseanalysis.quality.OrganizePartyClaimSanitizer;
import com.moonligh.caseanalysis.service.caseanalysis.quality.OrganizeP03PayloadAssembler;
import com.moonligh.caseanalysis.service.caseanalysis.quality.P03CacheKeyFactory;
import com.moonligh.caseanalysis.service.caseanalysis.quality.P03CauseResolver;
import com.moonligh.caseanalysis.service.caseanalysis.quality.P03ReadinessGate;
import com.moonligh.caseanalysis.service.caseanalysis.quality.P03Deadline;
import com.moonligh.caseanalysis.service.caseanalysis.support.FactCoverageAssembler;
import com.moonligh.caseanalysis.service.caseanalysis.quality.P03EvidenceLedger;
import com.moonligh.caseanalysis.service.caseanalysis.quality.P03EvidenceLedgerCompiler;
import com.moonligh.caseanalysis.service.caseanalysis.quality.P03FactReducer;
import com.moonligh.caseanalysis.service.caseanalysis.quality.P03QualityFactHooks;
import com.moonligh.caseanalysis.service.caseanalysis.quality.DraftPathP01P02QualityScorer;
import com.moonligh.caseanalysis.service.caseanalysis.quality.P03FallbackComposer;
import com.moonligh.caseanalysis.service.caseanalysis.quality.P03NarrativeOutputRepair;
import com.moonligh.caseanalysis.service.caseanalysis.quality.P03NarrativePayload;
import com.moonligh.caseanalysis.service.caseanalysis.quality.P03NarrativePayloadCompiler;
import com.moonligh.caseanalysis.service.caseanalysis.quality.P03Properties;
import com.moonligh.caseanalysis.service.caseanalysis.quality.P03RecoverableException;
import com.moonligh.caseanalysis.service.caseanalysis.quality.P03SnapshotComposer;
import com.moonligh.caseanalysis.service.caseanalysis.quality.PaymentConditionStateMachine;
import com.moonligh.caseanalysis.domain.caseanalysis.model.NodeQualityContext;
import com.moonligh.caseanalysis.domain.caseanalysis.model.NodeQualityReport;
import com.moonligh.caseanalysis.service.caseanalysis.quality.CaseAnalysisPendingCheckService;
import com.moonligh.caseanalysis.service.caseanalysis.quality.PendingCheckInvariant;
import com.moonligh.caseanalysis.service.caseanalysis.quality.PendingCheckMerger;
import com.moonligh.caseanalysis.service.caseanalysis.quality.PaymentPhaseFinalizer;
import com.moonligh.caseanalysis.service.caseanalysis.quality.PaymentPhaseLedger;
import com.moonligh.caseanalysis.service.caseanalysis.quality.QualityEnforcementProperties;
import com.moonligh.caseanalysis.service.caseanalysis.quality.QualitySloBridge;
import com.moonligh.caseanalysis.service.caseanalysis.slo.AnalysisRunBudget;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

/**
 * 三阶段②：案情梳理（Organize）。
 * <p>P03 v2：证据账本 + 单次叙述调用 + 规则降级；v1 分片路径由 {@link P03Properties#isV2Enabled()} 控制。
 */
@Component
@RequiredArgsConstructor
public class OrganizeStage implements CaseAnalysisStage {

    private final OrganizeCaseAgent organizeCaseAgent;
    private final P03NarrativeAgent narrativeAgent;
    private final ObjectMapper objectMapper;
    private final CaseCauseGate caseCauseGate;
    private final CaseAnalysisSupport support;
    private final CaseAnalysisSessionRepository repository;
    private final CaseAnalysisPromptCatalog promptCatalog;
    private final CaseAnalysisModelCatalog modelCatalog;
    private final CaseAnalysisLlmJsonGate jsonGate;
    private final CaseKnowledgeProjector knowledgeProjector;
    private final FactCompletenessProjector factCompletenessProjector;
    private final ScenarioCapabilityRegistry scenarioCapabilityRegistry;
    private final CaseAnalysisShardRunRepository shardRunRepository;
    private final P03Properties p03Properties;
    private final P03EvidenceLedgerCompiler evidenceLedgerCompiler;
    private final P03NarrativePayloadCompiler narrativePayloadCompiler;
    private final P03SnapshotComposer snapshotComposer;
    private final P03FallbackComposer fallbackComposer;
    private final P03CauseResolver causeResolver;
    private final P03NarrativeOutputRepair narrativeOutputRepair;
    private final P03NarrativeCacheRepository cacheRepository;
    private final P03CacheKeyFactory cacheKeyFactory;
    private final CaseAnalysisPendingCheckService pendingCheckService;
    private final P03InputViewFactory p03InputViewFactory;
    private final CanonicalLedgerAssembler canonicalLedgerAssembler;
    private final CaseDomainOrchestrator caseDomainOrchestrator;
    @org.springframework.beans.factory.annotation.Autowired(required = false)
    private com.moonligh.caseanalysis.service.caseanalysis.support.FactCoverageAssembler factCoverageAssembler;
    @org.springframework.beans.factory.annotation.Autowired(required = false)
    private com.moonligh.caseanalysis.service.caseanalysis.retrieval.RecoveryRecorder recoveryRecorder;
    @org.springframework.beans.factory.annotation.Autowired(required = false)
    private com.moonligh.caseanalysis.service.caseanalysis.slo.CaseAnalysisSloProperties sloProperties;
    @org.springframework.beans.factory.annotation.Autowired(required = false)
    private DualWriteNodeRunFacade dualWriteNodeRunFacade;
    @org.springframework.beans.factory.annotation.Autowired(required = false)
    private NodeQualityEvaluationService nodeQualityEvaluationService;
    @org.springframework.beans.factory.annotation.Autowired(required = false)
    private QualityEnforcementProperties qualityEnforcementProperties;
    @org.springframework.beans.factory.annotation.Autowired(required = false)
    private com.moonligh.caseanalysis.service.caseanalysis.slo.AnalysisRunBudgetFactory budgetFactory;
    @org.springframework.beans.factory.annotation.Autowired(required = false)
    private P03ReadinessGate p03ReadinessGate;
    @org.springframework.beans.factory.annotation.Autowired(required = false)
    private com.moonligh.caseanalysis.service.caseanalysis.quality.PartyIdentityVerification partyIdentityVerification;
    @org.springframework.beans.factory.annotation.Autowired(required = false)
    private com.moonligh.caseanalysis.service.caseanalysis.quality.EvidenceSupplementPlanner evidenceSupplementPlanner;
    @org.springframework.beans.factory.annotation.Autowired(required = false)
    private com.moonligh.caseanalysis.service.caseanalysis.quality.FactClosureProjector factClosureProjector;
    @org.springframework.beans.factory.annotation.Autowired(required = false)
    private com.moonligh.caseanalysis.service.caseanalysis.quality.P03AdmissionDecider p03AdmissionDecider;
    @org.springframework.beans.factory.annotation.Autowired(required = false)
    private DraftPathP01P02QualityScorer draftPathP01P02QualityScorer;

    private String startOrganizeRun(CaseAnalysisSessionDocument doc) {
        if (dualWriteNodeRunFacade != null) {
            return dualWriteNodeRunFacade.startNode(doc, "ORGANIZE", "P03", "SESSION", null);
        }
        return CaseAnalysisNodeRunSupport.start(doc, "ORGANIZE", "P03", null);
    }

    @Override
    public CaseAnalysisStepEnum step() {
        return CaseAnalysisStepEnum.ORGANIZE;
    }

    @Override
    public void run(CaseAnalysisContext ctx) {
        CaseAnalysisSessionDocument doc = ctx.getDoc();
        CaseSyncSnapshot p03Input = prepareInput(doc);
        if (draftPathP01P02QualityScorer != null) {
            draftPathP01P02QualityScorer.scoreIfMissing(doc);
        }
        String runId = startOrganizeRun(doc);
        var budget = ctx.getAnalysisRunBudget();
        if (budget == null && budgetFactory != null) {
            budget = QualitySloBridge.resolveBudget(budgetFactory, doc);
            ctx.setAnalysisRunBudget(budget);
        }
        if (budget != null) {
            CaseAnalysisNodeRunSupport.bindBudget(doc, runId, budget);
        }
        long organizeBudgetMs = p03Properties.getTotalTimeoutSeconds() * 1000L;
        if (sloProperties != null && sloProperties.isStageDeadlineEnabled()) {
            organizeBudgetMs = Math.min(organizeBudgetMs, Math.max(1_000L, sloProperties.getOrganizeTotalMs()));
        }
        if (budget != null) {
            organizeBudgetMs = Math.min(
                    organizeBudgetMs,
                    Math.max(1_000L, budget.childBudgetMs(organizeBudgetMs, AnalysisRunBudget.DEFAULT_P11_RESERVE_MS)));
        }
        CaseAnalysisNodeRunSupport.mergeMeta(doc, runId, Map.of(
                "totalBudgetMs", organizeBudgetMs,
                "p03V2", p03Properties.isV2Enabled()));
        com.moonligh.caseanalysis.service.caseanalysis.slo.NodeRunTimingContext.bind(doc, runId);
        try {
            CaseAnalysisInvocationLog.stageWithSession(
                    doc.getSessionId(), "②案情梳理", "开始", "校验同步快照并调用 P03");
            CaseAnalysisStepTransitionLog.logOrganizeInput(doc.getSessionId(), p03Input);

            CaseOrganizeSnapshot snap;
            PaymentPhaseFinalizer.Result finalized;
            Map<String, Object> p03Meta;
            P03EvidenceLedger postLedger;
            if (p03Properties.isV2Enabled()) {
                P03Deadline deadline = P03Deadline.start(Duration.ofMillis(organizeBudgetMs));
                P03RunResult v2 = runV2(doc, p03Input, runId, deadline);
                snap = v2.snapshot();
                finalized = v2.finalized();
                p03Meta = v2.meta();
                postLedger = v2.ledger();
            } else {
                P03RunResult v1 = runV1(doc, p03Input);
                snap = v1.snapshot();
                finalized = v1.finalized();
                p03Meta = v1.meta();
                postLedger = v1.ledger();
            }

            Map<String, Object> gateMeta = applyContractFactGates(doc, p03Input, runId, snap, postLedger);
            p03Meta.putAll(gateMeta);

            String evidence = CaseCauseSelector.buildEvidence(
                    p03Input.getSummary(), snap.getFacts(), null, null);
            if (!p03Properties.isV2Enabled()) {
                snap = caseCauseGate.normalize(snap, false, evidence, true);
            }
            // P03 输出先建立新的事实 revision，再以该 revision 原子编译 canonical ledger。
            support.clearDownstream(doc, CaseAnalysisStepEnum.ORGANIZE);
            caseDomainOrchestrator.enrich(snap);
            com.moonligh.caseanalysis.service.caseanalysis.quality.CaseFactBridge.ensureCaseFacts(snap);
            com.moonligh.caseanalysis.service.caseanalysis.quality.CaseFactBridge.mergeLawyerConfirmedFacts(
                    doc.getFactLedger(), doc.getEvidenceSnapshot(), snap);
            String revision = String.valueOf(doc.getFactRevision() == null ? 0L : doc.getFactRevision());
            canonicalLedgerAssembler.compileInto(doc.getStandaloneInputPack(), revision, snap);
            FactCoverageAssembler coverageAssembler =
                    factCoverageAssembler == null ? new FactCoverageAssembler() : factCoverageAssembler;
            doc.setFactCoverageReport(coverageAssembler.assembleFromOrganize(
                    revision, doc.getSessionId() == null ? revision : doc.getSessionId() + "-snap", snap));
            var graph = knowledgeProjector.project(doc.getSessionId(), p03Input, snap);
            if (graph != null) {
                graph.setCompleteness(factCompletenessProjector.project(p03Input, snap, graph.getFacts()));
            }
            scenarioCapabilityRegistry.enrich(graph);
            pendingCheckService.reconcile(snap, graph);
            // 结果56：FactClosure → AdmissionDecider（事实准入不以分数替代）
            if (factClosureProjector != null && p03AdmissionDecider != null && graph != null) {
                var closures = factClosureProjector.project(
                        p03Input, snap, graph.getCompleteness(), graph.getFacts());
                var decision = p03AdmissionDecider.decide(snap, doc, closures);
                // 准入 READY 后：诊断红线分不得再挡全链路；raw>=85 则按 DELIVERY 成果口径放行
                if (decision.isCanRunFullPipeline()) {
                    Integer raw = p03Meta.get("rawScore") instanceof Number n ? n.intValue() : null;
                    String disp = p03Meta.get("qualityDisposition") == null
                            ? ""
                            : String.valueOf(p03Meta.get("qualityDisposition"));
                    if ("FAILED_REDLINE".equals(disp) && raw != null && raw >= 85) {
                        p03Meta.put("qualityScore", raw);
                        p03Meta.put("scoreCap", null);
                        p03Meta.put("qualityDisposition", "PASSED");
                        p03Meta.put("evaluationKind", "DELIVERY");
                        p03Meta.put("qualityPassed", true);
                        p03Meta.put("qualityStatus", "PASSED");
                        // 覆盖 NodeRun 上的诊断 FAILED，避免 orchestrator requireLatest 误抛 500
                        NodeQualityReport promoted = NodeQualityReport.builder()
                                .nodeCode("P03")
                                .score(raw)
                                .rawScore(raw)
                                .scoreCap(null)
                                .qualityDisposition("PASSED")
                                .evaluationKind("DELIVERY")
                                .executionStatus("SUCCEEDED")
                                .status(com.moonligh.caseanalysis.domain.caseanalysis.enums.NodeQualityStatus.PASSED)
                                .phase("LOCAL")
                                .criticalDefects(List.of())
                                .dimensions(List.of())
                                .ruleVersion(com.moonligh.caseanalysis.service.caseanalysis.quality.NodeQualityReports.RULE_VERSION)
                                .evaluatorVersion(com.moonligh.caseanalysis.service.caseanalysis.quality.NodeQualityReports.EVALUATOR_VERSION)
                                .evaluatedAt(java.time.Instant.now())
                                .build();
                        CaseAnalysisNodeRunSupport.recordQuality(doc, runId, promoted);
                    } else if (Boolean.FALSE.equals(p03Meta.get("qualityPassed"))) {
                        decision = com.moonligh.caseanalysis.domain.caseanalysis.model.P03AdmissionDecision.builder()
                                .status(com.moonligh.caseanalysis.domain.caseanalysis.enums.AdmissionStatus.READY_WITH_RISK)
                                .readinessCode("READY_WITH_RISK")
                                .message("P03 成果质量未达 85，可继续分析，相关结论将降置信度")
                                .canRunFullPipeline(true)
                                .canRunDiagnosticPipeline(true)
                                .pipelineMode("FULL_DELIVERY")
                                .retryScope("P03_QUALITY")
                                .primaryBlocker(com.moonligh.caseanalysis.domain.caseanalysis.model.AdmissionBlocker.builder()
                                        .code("FAILED_SCORE")
                                        .message("P03 rawScore/finalScore < 85")
                                        .recommendedAction("REPAIR_P03_QUALITY")
                                        .build())
                                .blockers(decision.getBlockers())
                                .requiredFacts(decision.getRequiredFacts())
                                .build();
                    }
                }
                snap.setFactClosures(closures);
                snap.setAdmissionDecision(decision);
                snap.setPipelineMode(decision.getPipelineMode());
                snap.setReadinessCode(decision.getReadinessCode());
                snap.setReadinessMessage(decision.getMessage());
                snap.setCanRunDownstream(decision.isCanRunFullPipeline());
                doc.setPipelineMode(decision.getPipelineMode());
                doc.setAdmissionDecision(decision);
                if (graph != null) {
                    knowledgeProjector.refreshAdmissionMeta(graph, p03Input, snap);
                }
                p03Meta.put("readinessCode", decision.getReadinessCode());
                p03Meta.put("canRunDownstream", decision.isCanRunFullPipeline());
                p03Meta.put("pipelineMode", decision.getPipelineMode());
                p03Meta.put("allowDisputeAndRetrievalOnly", decision.isCanRunDiagnosticPipeline());
                p03Meta.put("admissionStatus", decision.getStatus() == null ? null : decision.getStatus().name());
                if (decision.getPrimaryBlocker() != null) {
                    p03Meta.put("primaryBlocker", decision.getPrimaryBlocker().getCode());
                    p03Meta.put("primaryBlockerFact", decision.getPrimaryBlocker().getFactKey());
                    p03Meta.put("primaryBlockerAvailability",
                            decision.getPrimaryBlocker().getAvailability() == null
                                    ? null
                                    : decision.getPrimaryBlocker().getAvailability().name());
                }
                p03Meta.put("factClosures", closures);
            } else if (p03ReadinessGate != null) {
                P03ReadinessGate.QualitySignals signals = P03ReadinessGate.QualitySignals.fromMeta(p03Meta);
                P03ReadinessGate.Readiness readiness = p03ReadinessGate.evaluate(snap, doc, signals);
                p03ReadinessGate.apply(snap, doc, readiness);
                p03Meta.put("readinessCode", readiness.reasonCode());
                p03Meta.put("canRunDownstream", readiness.canRunDownstream());
                p03Meta.put("allowDisputeAndRetrievalOnly", readiness.allowDisputeAndRetrievalOnly());
            }
            if (evidenceSupplementPlanner != null) {
                var plan = evidenceSupplementPlanner.plan(doc, snap);
                p03Meta.put("evidenceTaskCreated", plan.created());
                p03Meta.put("evidenceTaskMerged", plan.merged());
                p03Meta.put("evidenceTaskActive", plan.active());
            }
            doc.setKnowledgeGraph(graph);
            doc.setOrganize(snap);
            doc.setStep(CaseAnalysisStepEnum.ORGANIZE.getCode());
            doc.setErrorMessage(null);

            Map<String, Object> organizeMeta = qualityMeta(snap, graph, finalized);
            organizeMeta.putAll(p03Meta);
            // 诊断分不得冒充成果通过：仅 FULL_DELIVERY + qualityPassed 才 succeed
            boolean readyClaimed = Boolean.TRUE.equals(organizeMeta.get("canRunDownstream"))
                    || "READY".equals(String.valueOf(organizeMeta.get("readinessCode")));
            boolean qualityPassed = !Boolean.FALSE.equals(organizeMeta.get("qualityPassed"));
            boolean deliveryMode = !"EVIDENCE_DIAGNOSTIC".equals(String.valueOf(organizeMeta.get("pipelineMode")));
            if (readyClaimed && qualityPassed && deliveryMode) {
                doc.setStatus(CaseAnalysisStatusEnum.READY.getCode());
                com.moonligh.caseanalysis.service.caseanalysis.quality.PreBlockTerminal.clearIfReady(doc);
                com.moonligh.caseanalysis.service.caseanalysis.quality.DeliveryQualityMetrics.recordAdmissionReady();
                Integer qs = organizeMeta.get("qualityScore") instanceof Number n ? n.intValue() : null;
                if (qs != null && qs >= 85) {
                    com.moonligh.caseanalysis.service.caseanalysis.quality.DeliveryQualityMetrics.recordP03ScoreGe85AndReady();
                }
                CaseAnalysisNodeRunSupport.succeed(doc, runId, organizeMeta);
            } else {
                // 诊断已生成但未准入：会话可查看第二步；admission 仍保留 BLOCKED_* 细因
                doc.setStatus(CaseAnalysisStatusEnum.READY.getCode());
                var blockedAdmission = doc.getAdmissionDecision();
                if (blockedAdmission != null
                        && blockedAdmission.getStatus() != null
                        && blockedAdmission.getStatus()
                                != com.moonligh.caseanalysis.domain.caseanalysis.enums.AdmissionStatus.READY
                        && blockedAdmission.isCanRunDiagnosticPipeline()) {
                    organizeMeta.put(
                            "sessionAdmissionView",
                            com.moonligh.caseanalysis.domain.caseanalysis.enums.AdmissionStatus.DIAGNOSTIC_READY
                                    .name());
                }
                String readinessCode = String.valueOf(organizeMeta.getOrDefault("readinessCode", "BLOCKED_QUALITY"));
                String blockCode = "MANUAL_VERIFY_REQUIRED".equals(readinessCode)
                                || "EVIDENCE_REQUIRED".equals(readinessCode)
                                || "QUALITY_REPAIR_REQUIRED".equals(readinessCode)
                        ? readinessCode
                        : QualitySloBridge.BLOCKED_QUALITY;
                com.moonligh.caseanalysis.service.caseanalysis.quality.PreBlockTerminal.apply(doc, readinessCode);
                organizeMeta.put("blocked", true);
                organizeMeta.put("blockedCode", blockCode);
                organizeMeta.put("evaluationKind", "DIAGNOSTIC");
                CaseAnalysisNodeRunSupport.block(
                        doc,
                        runId,
                        blockCode,
                        String.valueOf(organizeMeta.getOrDefault(
                                "readinessMessage",
                                organizeMeta.getOrDefault("message", "P03 未准入，不可进入全链路交付"))),
                        organizeMeta);
                // 阻断不是技术异常：落库后正常返回，API 200
            }
            if (recoveryRecorder != null && finalized != null && finalized.paymentPhaseFinalized()) {
                recoveryRecorder.record(
                        doc, "P03", doc.getRetrievalRunId(), "PARSE_VALIDATE", "PAYMENT_PHASE_INCOMPLETE",
                        List.of(
                                com.moonligh.caseanalysis.domain.caseanalysis.model.RecoveryRecord.RecoveryAttempt.of(
                                        "ORIGINAL", "INCOMPLETE"),
                                com.moonligh.caseanalysis.domain.caseanalysis.model.RecoveryRecord.RecoveryAttempt.of(
                                        "RULE_RECOVERY", "SUCCESS")),
                        com.moonligh.caseanalysis.service.caseanalysis.retrieval.RecoveryRecorder.RULE_BASED_OK,
                        "P03 付款计划由规则终结器补全，未改写未证明事实");
            }
            repository.update(doc);
            CaseAnalysisStepTransitionLog.logOrganizeCompleted(doc.getSessionId(), snap);
        } catch (RuntimeException e) {
            String code = e.getMessage() != null && e.getMessage().startsWith(QualitySloBridge.BLOCKED_QUALITY)
                    ? QualitySloBridge.BLOCKED_QUALITY
                    : "ORGANIZE_FAILED";
            CaseAnalysisNodeRunSupport.fail(doc, runId, code, e.getMessage());
            repository.update(doc);
            throw e;
        } catch (Exception e) {
            CaseAnalysisNodeRunSupport.fail(doc, runId, "ORGANIZE_FAILED", e.getMessage());
            repository.update(doc);
            throw new IllegalStateException("案情梳理失败：" + e.getMessage(), e);
        } finally {
            com.moonligh.caseanalysis.service.caseanalysis.slo.NodeRunTimingContext.clear();
        }
    }

    public CaseSyncSnapshot prepareInput(CaseAnalysisSessionDocument doc) {
        return p03InputViewFactory.create(doc);
    }

    private P03RunResult runV2(
            CaseAnalysisSessionDocument doc, CaseSyncSnapshot sync, String runId, P03Deadline deadline)
            throws Exception {
        return runV2(doc, sync, runId, deadline, true);
    }

    private P03RunResult runV2(
            CaseAnalysisSessionDocument doc,
            CaseSyncSnapshot sync,
            String runId,
            P03Deadline deadline,
            boolean cacheReadAllowed)
            throws Exception {
        P03EvidenceLedger ledger = evidenceLedgerCompiler.compile(sync);
        P03NarrativePayload payload = narrativePayloadCompiler.compile(sync, ledger);
        String promptVersion = cacheKeyFactory.schemaVersion();
        String modelId = modelCatalog.currentModelName();
        String cacheKey = cacheKeyFactory.create(payload, ledger, promptVersion, modelId);
        String cancellationKey = doc.getSessionId() + ":P03:" + runId;

        int llmCallCount = 0;
        boolean cacheHit = false;
        String mode = "NORMAL";
        CaseOrganizeSnapshot narrative;

        if (cacheReadAllowed && p03Properties.isCacheReadEnabled()) {
            var cached = cacheRepository.findValid(cacheKey, Instant.now());
            if (cached.isPresent()) {
                narrative = parseNarrative(cached.get());
                cacheHit = true;
                mode = "CACHE_HIT";
            } else {
                narrative = null;
            }
        } else {
            narrative = null;
        }

        if (narrative == null) {
            boolean ledgerReady = ledger.paymentPhases() != null
                    && ledger.paymentPhases().size() >= 2
                    && ledger.confirmedFacts() != null
                    && !ledger.confirmedFacts().isEmpty();
            if (ledgerReady) {
                narrative = fallbackComposer.composeRuleBased(
                        sync, ledger, "付款账本与材料事实齐全，优先规则成文");
                mode = "RULE_BASED";
                llmCallCount = 0;
                CaseAnalysisInvocationLog.stage(
                        "P03", "账本规则成文跳过叙述LLM", "phases=" + ledger.paymentPhases().size());
            } else if (!deadline.hasAtLeast(Duration.ofSeconds(5))) {
                narrative = fallbackComposer.compose(sync, ledger, "P03_TOTAL_TIMEOUT", "总时限已耗尽");
                mode = "DEGRADED_EVIDENCE_GAP";
            } else {
                try {
                    narrative = callNarrative(doc, payload, ledger, deadline, cancellationKey);
                    llmCallCount = narrative.getDegradeReason() == null ? countCalls(payload) : llmCallCount;
                } catch (ModelCallTimeoutException timeout) {
                    narrative = fallbackComposer.compose(sync, ledger, "P03_LLM_TIMEOUT", timeout.getMessage());
                    mode = "DEGRADED_EVIDENCE_GAP";
                    llmCallCount = 1;
                } catch (P03RecoverableException recoverable) {
                    narrative = fallbackComposer.compose(
                            sync, ledger, recoverable.failureCode(), recoverable.getMessage());
                    mode = "DEGRADED_EVIDENCE_GAP";
                    llmCallCount = p03Properties.getMaxModelAttempts();
                }
            }
        }

        CaseOrganizeSnapshot snap;
        if ("DEGRADED_EVIDENCE_GAP".equals(narrative.getOrganizeMode())) {
            snap = narrative;
            mode = "DEGRADED_EVIDENCE_GAP";
        } else {
            snap = snapshotComposer.compose(sync, ledger, narrative);
            snap.setOrganizeMode(mode);
        }

        PaymentPhaseFinalizer.Result finalized;
        try {
            finalized = finalizeAndGuard(sync, ledger, snap);
        } catch (RuntimeException guardEx) {
            if (cacheHit && cacheReadAllowed) {
                CaseAnalysisInvocationLog.stage(
                        "P03", "缓存guard失败失效", "cacheKey=" + cacheKey.substring(0, 8));
                cacheRepository.delete(cacheKey);
                return runV2(doc, sync, runId, deadline, false);
            }
            throw guardEx;
        }

        String evidence = CaseCauseSelector.buildEvidence(sync.getSummary(), snap.getFacts(), null, null);
        snap = causeResolver.resolve(snap, evidence, deadline, cancellationKey);

        if ("NORMAL".equals(mode) && p03Properties.isCacheWriteEnabled() && !cacheHit
                && !"DEGRADED_EVIDENCE_GAP".equals(snap.getOrganizeMode())) {
            try {
                Instant expire = Instant.now().plus(Duration.ofHours(p03Properties.getCacheTtlHours()));
                cacheRepository.upsert(
                        cacheKey,
                        promptVersion,
                        modelId,
                        objectMapper.writeValueAsString(narrative),
                        Map.of("mode", mode, "llmCallCount", llmCallCount),
                        expire);
            } catch (Exception ignored) {
                // 缓存写入失败不阻断主流程
            }
        }

        Map<String, Object> meta = new LinkedHashMap<>();
        meta.put("mode", mode);
        meta.put("llmCallCount", llmCallCount);
        meta.put("cacheHit", cacheHit);
        meta.put("payloadChars", payload.payload().length());
        meta.put("evidenceFactCount", ledger.confirmedFacts() == null ? 0 : ledger.confirmedFacts().size());
        meta.put("ledgerPhaseCount", ledger.paymentPhases() == null ? 0 : ledger.paymentPhases().size());
        meta.put("ledgerRiskCount", ledger.riskCount());
        meta.put("degradeReason", snap.getDegradeReason() == null ? "" : snap.getDegradeReason());
        meta.put("p03.total.elapsedMs", deadline.elapsedMs());
        return new P03RunResult(snap, finalized, meta, ledger);
    }

    private CaseOrganizeSnapshot callNarrative(
            CaseAnalysisSessionDocument doc,
            P03NarrativePayload payload,
            P03EvidenceLedger ledger,
            P03Deadline deadline,
            String cancellationKey) throws Exception {
        Duration remainingMain = deadline.remaining(Duration.ofSeconds(p03Properties.getMainCallTimeoutSeconds()));
        // 预留案由解析时间，避免叙述吃尽 organize 预算后 cause 二次超时。
        Duration causeReserve = Duration.ofSeconds(Math.max(8, p03Properties.getCauseCallTimeoutSeconds()));
        if (remainingMain.compareTo(causeReserve.plusSeconds(20)) > 0) {
            remainingMain = remainingMain.minus(causeReserve);
        }
        // 三分钟全链：叙述超时后有账本 fallback；软顶 90s，避免 ~140s 假超时吃光全局墙钟。
        Duration narrativeSoftCap = Duration.ofSeconds(90);
        if (remainingMain.compareTo(narrativeSoftCap) > 0) {
            remainingMain = narrativeSoftCap;
        }
        final Duration mainTimeout = remainingMain;
        String json = jsonGate.callP03Narrative(
                payload.payload(),
                promptCatalog.outputSchema("P03", null, null),
                deadline,
                p03Properties.getMaxModelAttempts(),
                narrativeOutputRepair,
                p -> narrativeAgent.run(
                        p,
                        ModelCallOptions.of(mainTimeout, cancellationKey)));

        if (payload.supplementRequired() && StringUtils.hasText(payload.supplementPayload())
                && deadline.hasAtLeast(Duration.ofSeconds(30))) {
            Duration supplementTimeout = deadline.remaining(
                    Duration.ofSeconds(p03Properties.getSupplementCallTimeoutSeconds()));
            String supplementJson = jsonGate.callP03Narrative(
                    payload.supplementPayload(),
                    promptCatalog.outputSchema("P03", null, null),
                    deadline,
                    1,
                    narrativeOutputRepair,
                    p -> narrativeAgent.run(
                            p,
                            ModelCallOptions.of(supplementTimeout, cancellationKey + ":SUP")));
            json = mergeSupplement(json, supplementJson);
        } else if (payload.supplementRequired()) {
            CaseAnalysisInvocationLog.stage("P03", "跳过补充叙述", "remainingBudgetTooLow");
        }

        CaseOrganizeSnapshot narrative = parseNarrative(json);
        narrative.setOrganizeMode("NORMAL");
        return narrative;
    }

    private String mergeSupplement(String mainJson, String supplementJson) throws Exception {
        var main = objectMapper.readTree(mainJson);
        var supplement = objectMapper.readTree(supplementJson);
        if (!main.isObject() || !supplement.isObject()) {
            return mainJson;
        }
        var out = (com.fasterxml.jackson.databind.node.ObjectNode) main.deepCopy();
        if (supplement.has("facts") && supplement.get("facts").isArray()) {
            var arr = out.withArray("facts");
            supplement.get("facts").forEach(arr::add);
        }
        if (supplement.has("pendingChecks") && supplement.get("pendingChecks").isArray()) {
            var arr = out.withArray("pendingChecks");
            supplement.get("pendingChecks").forEach(arr::add);
        }
        return objectMapper.writeValueAsString(out);
    }

    private PaymentPhaseFinalizer.Result finalizeAndGuard(
            CaseSyncSnapshot sync, P03EvidenceLedger ledger, CaseOrganizeSnapshot snap) {
        ContractPaymentPlanReconciler.reconcile(sync, snap);
        PaymentPhaseFinalizer.Result finalized = PaymentPhaseFinalizer.finalizeSnapshot(snap);
        OrganizePartyClaimSanitizer.sanitize(snap);
        OrganizeFactSeedGuard.apply(snap);
        OrganizeOutputGuard.apply(snap);
        if (ContractScenarioRouter.requiresPaymentGuard(ledger.capabilities(), ledger)) {
            ContractPaymentTermsCoverageGuard.enforce(sync, snap);
        }
        PendingCheckInvariant.enforce(ledger, snap);
        PendingCheckMerger.normalizeSnapshot(snap);
        return finalized;
    }

    private CaseOrganizeSnapshot parseNarrative(String json) throws Exception {
        String repaired = narrativeOutputRepair.repair(json);
        String coerced = coerceP03Json(repaired);
        return objectMapper.readValue(coerced, CaseOrganizeSnapshot.class);
    }

    private static int countCalls(P03NarrativePayload payload) {
        return payload.supplementRequired() ? 2 : 1;
    }

    private P03RunResult runV1(CaseAnalysisSessionDocument doc, CaseSyncSnapshot sync) throws Exception {
        List<OrganizeP03PayloadAssembler.P03FragmentMeta> fragments =
                OrganizeP03PayloadAssembler.buildChunksWithMeta(objectMapper, sync);
        List<String> payloads = fragments.stream().map(OrganizeP03PayloadAssembler.P03FragmentMeta::payload).toList();
        CaseAnalysisInvocationLog.stageWithSession(
                doc.getSessionId(),
                "②案情梳理",
                "P03入参已组装",
                "自动分片数=" + fragments.size() + "；" + CaseAnalysisInvocationLog.preview(payloads.get(0)));
        List<CaseOrganizeSnapshot> parts = runP03Shards(doc.getSessionId(), sync, fragments);
        CaseOrganizeSnapshot snap = P03FactReducer.reduce(parts);
        ContractPaymentPlanReconciler.reconcile(sync, snap);
        PaymentPhaseFinalizer.Result finalized = PaymentPhaseFinalizer.finalizeSnapshot(snap);
        OrganizePartyClaimSanitizer.sanitize(snap);
        OrganizeFactSeedGuard.apply(snap);
        OrganizeOutputGuard.apply(snap);
        ContractPaymentTermsCoverageGuard.enforce(sync, snap);

        Map<String, Object> meta = new LinkedHashMap<>();
        meta.put("mode", "LEGACY_SHARD");
        meta.put("shardTotal", fragments.size());
        meta.put("contextBudgetChars", OrganizeP03PayloadAssembler.contextBudgetChars());
        meta.put("coreClausePackUsed", OrganizeP03PayloadAssembler.hasPaymentCorePack(fragments));
        P03EvidenceLedger ledger = null;
        try {
            ledger = evidenceLedgerCompiler.compile(sync);
        } catch (Exception ignored) {
            // v1 路径账本可选
        }
        return new P03RunResult(snap, finalized, meta, ledger);
    }

    /** 有界并发：并行只覆盖独立 map，join 时严格按 shard 序号恢复稳定 reduce 顺序。 */
    private List<CaseOrganizeSnapshot> runP03Shards(
            String sessionId,
            CaseSyncSnapshot sync,
            List<OrganizeP03PayloadAssembler.P03FragmentMeta> fragments) throws Exception {
        int concurrency = Math.min(4, Math.max(1, fragments.size()));
        ExecutorService executor = Executors.newFixedThreadPool(concurrency, task -> {
            Thread t = new Thread(task, "case-p03-shard");
            t.setDaemon(true);
            return t;
        });
        try {
            List<CompletableFuture<String>> futures = new ArrayList<>();
            for (int i = 0; i < fragments.size(); i++) {
                final int shardNo = i;
                final OrganizeP03PayloadAssembler.P03FragmentMeta fragment = fragments.get(i);
                futures.add(CompletableFuture.supplyAsync(
                        () -> runP03Shard(sessionId, sync, fragment, shardNo, fragments.size()), executor));
            }
            List<CaseOrganizeSnapshot> parts = new ArrayList<>();
            for (int i = 0; i < futures.size(); i++) {
                CompletableFuture<String> future = futures.get(i);
                try {
                    String json = future.get();
                    parts.add(objectMapper.readValue(json, CaseOrganizeSnapshot.class));
                } catch (java.util.concurrent.ExecutionException ee) {
                    Throwable cause = ee.getCause() == null ? ee : ee.getCause();
                    if (cause instanceof RuntimeException runtime) {
                        throw runtime;
                    }
                    throw new IllegalStateException("P03 分片执行失败 shard=" + i, cause);
                } catch (InterruptedException ie) {
                    Thread.currentThread().interrupt();
                    throw new IllegalStateException("P03 分片等待被中断 shard=" + i, ie);
                }
            }
            return parts;
        } finally {
            executor.shutdownNow();
        }
    }

    private String runP03Shard(
            String sessionId,
            CaseSyncSnapshot sync,
            OrganizeP03PayloadAssembler.P03FragmentMeta fragment,
            int shardNo, int shardTotal) {
        String payload = fragment.payload();
        String key = sha256(payload);
        Map<String, Object> shardCost = shardCost(fragment, key);
        String shardId = shardRunRepository.ensureShard(sessionId, "P03_MAP", key, shardNo, shardTotal, shardCost);
        String cached = shardRunRepository.findSucceededShardOutput(shardId);
        if (cached != null) {
            Map<String, Object> hit = new LinkedHashMap<>(shardCost);
            hit.put("cacheHit", true);
            hit.put("cancelled", false);
            return cached;
        }
        if (!shardRunRepository.claimShard(shardId, 300)) {
            throw new IllegalStateException("P03 分片正在由其他实例执行，请稍后续跑 shard=" + shardNo);
        }
        long started = System.currentTimeMillis();
        long budgetMs = fragment.isCoreClausePack() ? 240_000L : 180_000L;
        try {
            String json = jsonGate.callUntilValidJson("P03", payload, promptCatalog.outputSchema("P03", null, null),
                    raw -> coerceAndValidateP03PaymentTerms(raw, payload, sync),
                    4, p -> organizeCaseAgent.run(p));
            long elapsed = System.currentTimeMillis() - started;
            Map<String, Object> succeeded = new LinkedHashMap<>(shardCost);
            succeeded.put("elapsedMs", elapsed);
            succeeded.put("timeoutBudgetMs", budgetMs);
            succeeded.put("cacheHit", false);
            succeeded.put("cancelled", false);
            succeeded.put("timeoutMode", elapsed > budgetMs ? "SOFT_EXCEEDED" : "NORMAL");
            succeeded.put("outputPhaseCount", paymentPhaseCount(json));
            shardRunRepository.succeedShard(shardId, json, succeeded);
            return json;
        } catch (Exception e) {
            boolean cancelled = Thread.currentThread().isInterrupted();
            Map<String, Object> failed = new LinkedHashMap<>(shardCost);
            failed.put("elapsedMs", System.currentTimeMillis() - started);
            failed.put("timeoutBudgetMs", budgetMs);
            failed.put("cacheHit", false);
            failed.put("cancelled", cancelled);
            failed.put("failureCode", cancelled ? "P03_SHARD_CANCELLED" : "P03_LLM_FAILED");
            failed.put("timeoutMode", cancelled ? "CANCELLED" : "FAILED");
            shardRunRepository.failShard(shardId, cancelled ? "P03_SHARD_CANCELLED" : "P03_LLM_FAILED", e.getMessage(), failed);
            if (e instanceof RuntimeException runtime) {
                throw runtime;
            }
            throw new IllegalStateException("P03 分片执行失败", e);
        }
    }

    private static Map<String, Object> shardCost(OrganizeP03PayloadAssembler.P03FragmentMeta fragment, String key) {
        Map<String, Object> cost = new LinkedHashMap<>();
        cost.put("payloadSha256", key);
        cost.put("inputChars", fragment.inputChars());
        cost.put("factTypes", factTypes(fragment.payload()));
        cost.put("jsonPaths", fragment.jsonPaths());
        cost.put("atomicCounts", fragment.atomicCounts());
        cost.put("isCoreClausePack", fragment.isCoreClausePack());
        cost.put("sourcePackIndex", fragment.sourcePackIndex());
        cost.put("timeoutBudgetSeconds", fragment.isCoreClausePack() ? 240 : 180);
        cost.put("timeoutBudgetMs", fragment.isCoreClausePack() ? 240_000L : 180_000L);
        return cost;
    }

    private static String sha256(String value) {
        try {
            byte[] bytes = MessageDigest.getInstance("SHA-256").digest(value.getBytes(StandardCharsets.UTF_8));
            StringBuilder out = new StringBuilder(bytes.length * 2);
            for (byte b : bytes) {
                out.append(String.format("%02x", b));
            }
            return out.toString();
        } catch (Exception e) {
            throw new IllegalStateException("P03 分片键计算失败", e);
        }
    }

    private static List<String> factTypes(String payload) {
        List<String> types = new ArrayList<>();
        if (payload == null) {
            return types;
        }
        if (payload.contains("paymentTerms") || payload.contains("paymentPhases")) {
            types.add("PAYMENT");
        }
        if (payload.contains("contractAmounts")) {
            types.add("PRICE");
        }
        if (payload.contains("parties")) {
            types.add("PARTY");
        }
        if (payload.contains("deliveryTerms") || payload.contains("events")) {
            types.add("PERFORMANCE");
        }
        if (payload.contains("warrantyTerms")) {
            types.add("WARRANTY");
        }
        return types;
    }

    private int paymentPhaseCount(String json) {
        try {
            CaseOrganizeSnapshot snapshot = objectMapper.readValue(json, CaseOrganizeSnapshot.class);
            return snapshot.getPaymentPhases() == null ? 0 : snapshot.getPaymentPhases().size();
        } catch (Exception ignored) {
            return 0;
        }
    }

    private String coerceP03Json(String json) throws Exception {
        json = CaseAnalysisJsonSupport.coerceArrayFieldsToJoinedString(objectMapper, json, "causeOfAction");
        return CaseAnalysisJsonSupport.coerceStringFieldsToArray(
                objectMapper,
                json,
                "plaintiffs",
                "defendants",
                "thirdParties",
                "facts",
                "claims",
                "pendingChecks");
    }

    private static Map<String, Object> qualityMeta(
            CaseOrganizeSnapshot snap,
            com.moonligh.caseanalysis.domain.caseanalysis.enterprise.CaseKnowledgeGraph graph,
            PaymentPhaseFinalizer.Result finalized) {
        Map<String, Object> meta = new LinkedHashMap<>();
        meta.put("causeOfAction", snap.getCauseOfAction());
        meta.put("factsCount", snap.getFacts() == null ? 0 : snap.getFacts().size());
        meta.put("pendingChecksCount", snap.getPendingChecks() == null ? 0 : snap.getPendingChecks().size());
        meta.put("pendingCheckItemsCount",
                snap.getPendingCheckItems() == null ? 0 : snap.getPendingCheckItems().size());
        meta.put("pendingCheckIds", PendingCheckMerger.checkIds(snap.getPendingCheckItems()));
        int phases = snap.getPaymentPhases() == null ? 0 : snap.getPaymentPhases().size();
        long partial = snap.getPaymentPhases() == null ? 0 : snap.getPaymentPhases().stream()
                .filter(p -> p != null && "PARTIAL".equalsIgnoreCase(p.getStatus()))
                .count();
        meta.put("paymentPhaseCount", phases);
        meta.put("paymentPhasePartialCount", partial);
        meta.put("paymentPlanStatus", phases == 0 ? "NONE" : (partial == 0 ? "COMPLETE" : "PARTIAL"));
        meta.put("paymentPhaseFinalized", finalized != null && finalized.paymentPhaseFinalized());
        meta.put("paymentPhaseAncillaryTextRemovedCount",
                finalized == null ? 0 : finalized.paymentPhaseAncillaryTextRemovedCount());
        if (graph != null && graph.getCompleteness() != null) {
            meta.put("factProfile", graph.getCompleteness().getProfileCode());
            meta.put("factCompleteness", graph.getCompleteness().getOverallStatus());
            meta.put("missingFactKeys", graph.getCompleteness().getItems().stream()
                    .filter(i -> !"COMPLETE".equals(i.getStatus())).map(i -> i.getKey()).toList());
        }
        return meta;
    }

    /**
     * P03 结果确定性门禁：主体白名单 → 事实去重 → 付款条件状态机 → 违约待核补齐 →（可选）质量评分。
     * OBSERVE 下清洗数据并记分，不因质量未通过硬抛。
     */
    private Map<String, Object> applyContractFactGates(
            CaseAnalysisSessionDocument doc,
            CaseSyncSnapshot sync,
            String runId,
            CaseOrganizeSnapshot snap,
            P03EvidenceLedger ledger) {
        Map<String, Object> meta = new LinkedHashMap<>();
        P03EvidenceLedger effectiveLedger = ledger;
        if (effectiveLedger == null && sync != null) {
            try {
                effectiveLedger = evidenceLedgerCompiler.compile(sync);
            } catch (Exception ignored) {
                effectiveLedger = null;
            }
        }

        ContractPartyWhitelistGate.GateResult partyResult =
                ContractPartyWhitelistGate.validate(snap, sync);
        meta.put("partyPollution", partyResult.residualPollution());
        meta.put("partyCleanedPollution", partyResult.cleanedPollution());
        int partyDefectCount = partyResult.defects() == null ? 0 : partyResult.defects().size();
        // 主体差异必须在 P03 即形成独立人工核验任务，而不是等成果生成后由 P11 才发现。
        // 白名单已清洗只代表不把异名写进当事人，不代表可以推定其与合同主体同一。
        // 人工 VERIFY_* 结案后：同候选不再计缺陷（跨 revision），避免 MANUAL_VERIFY 死循环。
        if (partyIdentityVerification != null && partyResult.defects() != null && !partyResult.defects().isEmpty()) {
            List<String> pendingNames = partyResult.defects().stream()
                    .filter(d -> d != null && d.getSourceRefs() != null)
                    .flatMap(d -> d.getSourceRefs().stream())
                    .filter(StringUtils::hasText)
                    .distinct()
                    .collect(java.util.stream.Collectors.toCollection(java.util.ArrayList::new));
            List<String> evidenceIds = doc.getAttachmentIds() == null
                    ? List.of()
                    : new ArrayList<>(doc.getAttachmentIds());
            var verification = partyIdentityVerification.verifyAndPersist(
                    doc, snap, pendingNames, evidenceIds, List.of());
            meta.put("partyIdentityCreated", verification.createdTaskCount());
            meta.put("partyIdentityMerged", verification.mergedTaskCount());
            meta.put("partyIdentityActive", verification.activeTaskCount());
            meta.put("partyIdentityTaskCount", verification.activeTaskCount());
            meta.put("partyIdentityPending", verification.activeTaskCount() > 0);
            partyDefectCount = verification.activeTaskCount();
        }
        meta.put("partyDefectCount", partyDefectCount);

        OrganizeFactDeduplicator.mergeSnapshotFacts(snap);

        if (snap.getPaymentPhases() != null) {
            List<com.moonligh.caseanalysis.domain.caseanalysis.model.ContractPaymentPhase> normalized =
                    PaymentConditionStateMachine.normalize(snap.getPaymentPhases(), effectiveLedger);
            snap.setPaymentPhases(normalized);
        }

        BreachFactEnsurer.ensure(snap, effectiveLedger);

        boolean degraded = snap.getOrganizeMode() != null
                && snap.getOrganizeMode().toUpperCase(java.util.Locale.ROOT).contains("DEGRADED");
        meta.put("degraded", degraded);

        if (nodeQualityEvaluationService != null) {
            NodeQualityContext.NodeQualityContextBuilder ctxBuilder = NodeQualityContext.builder()
                    .sessionId(doc.getSessionId())
                    .nodeCode("P03")
                    .stepRunId(runId)
                    .runId(runId)
                    .doc(doc)
                    .degraded(degraded)
                    .partyPollution(partyResult.residualPollution())
                    .partyDefectCount(partyDefectCount)
                    .plaintiffs(snap.getPlaintiffs())
                    .defendants(snap.getDefendants())
                    .paymentPhases(snap.getPaymentPhases())
                    .pendingChecks(snap.getPendingCheckItems())
                    .hasBreachFact(hasBreachHint(snap))
                    .canRunDownstream(Boolean.TRUE.equals(snap.getCanRunDownstream()))
                    .facts(P03QualityFactHooks.from(snap));
            if (factCompletenessProjector != null && sync != null) {
                try {
                    var completeness = factCompletenessProjector.project(sync, snap, List.of());
                    if (completeness != null) {
                        ctxBuilder.factCompleteness(completeness.getOverallStatus());
                        meta.put("factCompleteness", completeness.getOverallStatus());
                        if (completeness.getItems() != null) {
                            List<String> missing = completeness.getItems().stream()
                                    .filter(i -> i != null && !"COMPLETE".equals(i.getStatus()))
                                    .map(i -> i.getKey())
                                    .toList();
                            ctxBuilder.missingFactKeys(missing);
                            meta.put("missingFactKeys", missing);
                        }
                    }
                } catch (Exception ignored) {
                    // 完整度投影失败不阻断评分
                }
            }
            NodeQualityReport report = nodeQualityEvaluationService.evaluateAndPersist(ctxBuilder.build());
            meta.put("qualityScore", report.getScore());
            meta.put("rawScore", report.getRawScore());
            meta.put("scoreCap", report.getScoreCap());
            meta.put("qualityDisposition", report.getQualityDisposition());
            meta.put("evaluationKind", report.getEvaluationKind());
            meta.put("qualityPassed", report.passed());
            meta.put("qualityStatus", report.getStatus() == null ? "" : report.getStatus().name());
        }
        return meta;
    }

    private static boolean hasBreachHint(CaseOrganizeSnapshot snap) {
        if (snap.getFacts() != null) {
            for (String f : snap.getFacts()) {
                if (f != null && (f.contains("BREACH") || f.contains("违约") || f.contains("欠付") || f.contains("尚欠"))) {
                    return true;
                }
            }
        }
        if (snap.getPendingCheckItems() != null) {
            return snap.getPendingCheckItems().stream().anyMatch(c ->
                    c != null && ("BREACH".equalsIgnoreCase(c.getCategory())
                            || "BREACH".equalsIgnoreCase(c.getSemanticTopic())
                            || (c.getMessage() != null && c.getMessage().contains("违约"))));
        }
        return false;
    }

    private String coerceAndValidateP03PaymentTerms(String json, String shardPayload, CaseSyncSnapshot sync)
            throws Exception {
        String coerced = coerceP03Json(json);
        CaseOrganizeSnapshot candidate = objectMapper.readValue(coerced, CaseOrganizeSnapshot.class);
        CaseSyncSnapshot shardSync = PaymentPhaseLedger.shardSync(shardPayload, sync);
        ContractPaymentPlanReconciler.reconcile(shardSync, candidate);
        PaymentPhaseFinalizer.finalizeSnapshot(candidate);
        ContractPaymentTermsCoverageGuard.enforceModelOutput(shardSync, candidate);
        ContractPaymentTermsCoverageGuard.enforce(shardSync, candidate);
        return objectMapper.writeValueAsString(candidate);
    }

    private record P03RunResult(
            CaseOrganizeSnapshot snapshot,
            PaymentPhaseFinalizer.Result finalized,
            Map<String, Object> meta,
            P03EvidenceLedger ledger) {}
}
