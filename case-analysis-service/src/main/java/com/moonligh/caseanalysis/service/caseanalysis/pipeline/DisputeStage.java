package com.moonligh.caseanalysis.service.caseanalysis.pipeline;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.moonligh.caseanalysis.domain.caseanalysis.enums.CaseAnalysisStatusEnum;
import com.moonligh.caseanalysis.domain.caseanalysis.enums.CaseAnalysisStepEnum;
import com.moonligh.caseanalysis.domain.caseanalysis.model.CaseDisputeItem;
import com.moonligh.caseanalysis.domain.caseanalysis.model.CaseOrganizeSnapshot;
import com.moonligh.caseanalysis.domain.caseanalysis.model.DisputeInputView;
import com.moonligh.caseanalysis.domain.caseanalysis.model.NormalizedOrganize;
import com.moonligh.caseanalysis.domain.caseanalysis.model.LegalRetrievalPlan;
import com.moonligh.caseanalysis.domain.caseanalysis.model.RetrievalClosureRecord;
import com.moonligh.caseanalysis.domain.caseanalysis.model.StatuteResolutionTask;
import com.moonligh.caseanalysis.domain.caseanalysis.model.McpInvocationRecord;
import com.moonligh.caseanalysis.infra.caprompt.CaseAnalysisPromptCatalog;
import com.moonligh.caseanalysis.infra.caseanalysis.CaseAnalysisSessionDocument;
import com.moonligh.caseanalysis.infra.caseanalysis.CaseAnalysisSessionRepository;
import com.moonligh.caseanalysis.infra.pkulaw.PkuLawProperties;
import com.moonligh.caseanalysis.domain.document.res.DocumentPanelItem;
import com.moonligh.caseanalysis.service.caseanalysis.CaseAnalysisJsonSupport;
import com.moonligh.caseanalysis.service.caseanalysis.CaseAnalysisNodeRunSupport;
import com.moonligh.caseanalysis.service.caseanalysis.DualWriteNodeRunFacade;
import com.moonligh.caseanalysis.service.caseanalysis.CaseAnalysisSupport;
import com.moonligh.caseanalysis.service.caseanalysis.CanonicalIssueAnalysisService;
import com.moonligh.caseanalysis.service.caseanalysis.agent.DisputeFocusAgent;
import com.moonligh.caseanalysis.service.caseanalysis.contract.CaseAnalysisLlmJsonGate;
import com.moonligh.caseanalysis.service.caseanalysis.normalize.OrganizeNormalizer;
import com.moonligh.caseanalysis.service.caseanalysis.project.CaseAnalysisStageProjector;
import com.moonligh.caseanalysis.service.caseanalysis.quality.DisputeCoverageGuard;
import com.moonligh.caseanalysis.service.caseanalysis.quality.DisputeElaborateFallback;
import com.moonligh.caseanalysis.service.caseanalysis.quality.DisputeOutputGuard;
import com.moonligh.caseanalysis.service.caseanalysis.quality.DisputeQualityGate;
import com.moonligh.caseanalysis.service.caseanalysis.quality.PaymentPlanConsistencyGate;
import com.moonligh.caseanalysis.service.caseanalysis.quality.LawApplyHitFilter;
import com.moonligh.caseanalysis.domain.caseanalysis.model.FactBullet;
import com.moonligh.caseanalysis.service.caseanalysis.logging.CaseAnalysisInvocationLog;
import com.moonligh.caseanalysis.service.caseanalysis.tool.LegalRetrievalTools;
import com.moonligh.caseanalysis.service.caseanalysis.enterprise.ScenarioCapabilityRegistry;
import com.moonligh.caseanalysis.service.caseanalysis.context.CaseContextCompiler;
import com.moonligh.caseanalysis.service.caseanalysis.retrieval.LegalRetrievalPlanner;
import com.moonligh.caseanalysis.service.caseanalysis.retrieval.LegalRetrievalPlanValidator;
import com.moonligh.caseanalysis.service.caseanalysis.retrieval.RecoveryRecorder;
import com.moonligh.caseanalysis.service.caseanalysis.retrieval.StatuteCandidateNormalizer;
import com.moonligh.caseanalysis.service.caseanalysis.retrieval.StatuteResolutionClosureUpdater;
import com.moonligh.caseanalysis.service.caseanalysis.retrieval.StatuteResolutionRepairScheduler;
import com.moonligh.caseanalysis.service.caseanalysis.retrieval.StatuteResolutionTaskRunner;
import com.moonligh.caseanalysis.service.caseanalysis.authority.AuthorityCitation;
import com.moonligh.caseanalysis.service.caseanalysis.authority.LegalResearchSnapshot;
import com.moonligh.caseanalysis.service.caseanalysis.authority.LegalResearchSnapshotFactory;
import com.moonligh.caseanalysis.service.caseanalysis.dispute.ContractIssueCandidateFactory;
import com.moonligh.caseanalysis.service.caseanalysis.dispute.DeterministicDisputeCandidateFactory;
import com.moonligh.caseanalysis.service.caseanalysis.dispute.DisputeTitleRenderer;
import com.moonligh.caseanalysis.service.caseanalysis.dispute.IssueCandidate;
import com.moonligh.caseanalysis.service.caseanalysis.dispute.P04RootCauseProperties;
import com.moonligh.caseanalysis.service.caseanalysis.dispute.profile.ContractIssueProfile;
import com.moonligh.caseanalysis.service.caseanalysis.dispute.profile.ContractIssueProfileBuilder;
import com.moonligh.caseanalysis.service.caseanalysis.opinion.P05BatchElaborator;
import com.moonligh.caseanalysis.service.caseanalysis.opinion.P05OutputValidator;
import com.moonligh.caseanalysis.service.caseanalysis.evidence.EvidenceRequest;
import com.moonligh.caseanalysis.service.caseanalysis.evidence.EvidenceResolverRegistry;
import com.moonligh.caseanalysis.service.caseanalysis.evidence.ToolEvidence;
import com.moonligh.caseanalysis.service.caseanalysis.retrieval.RetrievalClosure;
import com.moonligh.caseanalysis.service.caseanalysis.retrieval.RetrievalClosureService;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.time.LocalDateTime;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

/**
 * 三阶段③：争议焦点（Dispute）。
 * <p>根治路径（默认）：P03 画像 → 本地法源快照 → 确定性争点 → P05 阐述；正常合同零在线 MCP。
 * <p>旧路径（开关关闭）：P04 模型生成 → LegalRetrievalPlanner/MCP → P05 → 同步条文解析。
 */
@Component
@RequiredArgsConstructor
public class DisputeStage implements CaseAnalysisStage {

    private final DisputeFocusAgent disputeFocusAgent;
    private final LegalRetrievalTools legalRetrievalTools;
    private final ObjectMapper objectMapper;
    private final CaseAnalysisSupport support;
    private final CaseAnalysisSessionRepository repository;
    private final CaseAnalysisPromptCatalog promptCatalog;
    private final CaseAnalysisLlmJsonGate jsonGate;
    private final DisputeCoverageGuard disputeCoverageGuard;
    /** 把用户确认的梳理整理成编号要点，不改 doc.organize。 */
    private final OrganizeNormalizer organizeNormalizer;
    /** 把整理结果裁成 P04/P05 视图，禁止把原始梳理 JSON 整包下传。 */
    private final CaseAnalysisStageProjector stageProjector;
    private final PkuLawProperties pkuLawProperties;
    private final ScenarioCapabilityRegistry scenarioCapabilityRegistry;
    /** 节点上下文编译器：禁止将完整知识图谱直接下传 P04。 */
    private final CaseContextCompiler contextCompiler;
    private final EvidenceResolverRegistry evidenceResolverRegistry;
    private final PaymentPlanConsistencyGate paymentPlanConsistencyGate;
    @org.springframework.beans.factory.annotation.Autowired(required = false)
    private DualWriteNodeRunFacade dualWriteNodeRunFacade;
    @org.springframework.beans.factory.annotation.Autowired(required = false)
    private StatuteResolutionTaskRunner statuteResolutionTaskRunner;
    @org.springframework.beans.factory.annotation.Autowired(required = false)
    private LegalRetrievalPlanner legalRetrievalPlanner;
    @org.springframework.beans.factory.annotation.Autowired(required = false)
    private RecoveryRecorder recoveryRecorder;
    @org.springframework.beans.factory.annotation.Autowired(required = false)
    private StatuteResolutionRepairScheduler statuteResolutionRepairScheduler;
    @org.springframework.beans.factory.annotation.Autowired(required = false)
    private P04RootCauseProperties p04RootCauseProperties;
    @org.springframework.beans.factory.annotation.Autowired(required = false)
    private ContractIssueProfileBuilder contractIssueProfileBuilder;
    @org.springframework.beans.factory.annotation.Autowired(required = false)
    private LegalResearchSnapshotFactory legalResearchSnapshotFactory;
    @org.springframework.beans.factory.annotation.Autowired(required = false)
    private DeterministicDisputeCandidateFactory deterministicDisputeCandidateFactory;
    @org.springframework.beans.factory.annotation.Autowired(required = false)
    private ContractIssueCandidateFactory contractIssueCandidateFactory;
    @org.springframework.beans.factory.annotation.Autowired(required = false)
    private RetrievalClosureService retrievalClosureService;
    @org.springframework.beans.factory.annotation.Autowired(required = false)
    private DisputeTitleRenderer disputeTitleRenderer;
    @org.springframework.beans.factory.annotation.Autowired(required = false)
    private P05OutputValidator p05OutputValidator;
    @org.springframework.beans.factory.annotation.Autowired(required = false)
    private P05BatchElaborator p05BatchElaborator;
    @org.springframework.beans.factory.annotation.Autowired(required = false)
    private CanonicalIssueAnalysisService canonicalIssueAnalysisService;
    @org.springframework.beans.factory.annotation.Autowired(required = false)
    private com.moonligh.caseanalysis.service.caseanalysis.slo.CaseAnalysisSloProperties sloProperties;
    @org.springframework.beans.factory.annotation.Autowired(required = false)
    private com.moonligh.caseanalysis.service.caseanalysis.quality.NodeQualityEvaluationService nodeQualityEvaluationService;
    @org.springframework.beans.factory.annotation.Autowired(required = false)
    private com.moonligh.caseanalysis.service.caseanalysis.quality.QualityEnforcementProperties qualityEnforcementProperties;
    @org.springframework.beans.factory.annotation.Autowired(required = false)
    private com.moonligh.caseanalysis.service.caseanalysis.slo.AnalysisRunBudgetFactory budgetFactory;

    private String startDisputeRun(CaseAnalysisSessionDocument doc, String nodeCode) {
        if (dualWriteNodeRunFacade != null) {
            return dualWriteNodeRunFacade.startNode(doc, "DISPUTE", nodeCode, "SESSION", null);
        }
        return CaseAnalysisNodeRunSupport.start(doc, "DISPUTE", nodeCode, null);
    }

    @Override
    public CaseAnalysisStepEnum step() {
        return CaseAnalysisStepEnum.DISPUTE;
    }

    @Override
    public void run(CaseAnalysisContext ctx) {
        CaseAnalysisSessionDocument doc = ctx.getDoc();
        if (doc.getOrganize() == null) {
            throw new IllegalArgumentException("请先完成案情梳理");
        }
        if (ctx.getAnalysisRunBudget() == null && budgetFactory != null) {
            ctx.setAnalysisRunBudget(
                    com.moonligh.caseanalysis.service.caseanalysis.quality.QualitySloBridge.resolveBudget(
                            budgetFactory, doc));
        }
        String p04RunId = null;
        String p05RunId = null;
        try {
            CaseAnalysisInvocationLog.stageWithSession(
                    doc.getSessionId(), "③争议焦点", "开始", "P04生成→检索→P05阐述");
            CaseOrganizeSnapshot organize = doc.getOrganize();
            String causeCode = organize.getCauseCode();
            String causeName = organize.getCauseOfAction();
            List<String> overlays = scenarioCapabilityRegistry.overlays(doc.getKnowledgeGraph(), "P04");

            // ---- P04：候选焦点（根治路径 / 旧 MCP 路径）----
            p04RunId = startDisputeRun(doc, "P04");
            if (ctx.getAnalysisRunBudget() != null) {
                CaseAnalysisNodeRunSupport.bindBudget(doc, p04RunId, ctx.getAnalysisRunBudget());
            }
            NormalizedOrganize normalized = organizeNormalizer.normalize(organize);
            DisputeInputView inputView = stageProjector.projectDisputeInput(normalized);
            CaseAnalysisStepTransitionLog.logDisputeInput(doc.getSessionId(), inputView);
            support.clearDownstream(doc, CaseAnalysisStepEnum.DISPUTE);
            var compiledP04 = compiler().compileP04(doc, inputView);
            CaseAnalysisNodeRunSupport.mergeMeta(doc, p04RunId, Map.of("contextManifest", compiledP04.getManifest()));
            attachEvidenceTrace(doc, p04RunId, "P04", causeName);

            List<CaseDisputeItem> candidates;
            List<Map<String, Object>> retrievalByDispute;
            LegalResearchSnapshot researchSnapshot = null;
            boolean rootCause = useRootCausePath();
            List<IssueCandidate> issueCandidates = contractIssueCandidateFactory == null
                    ? List.of()
                    : contractIssueCandidateFactory.create(normalized, organize);
            if (rootCause) {
                ContractIssueProfile profile = contractIssueProfileBuilder.build(organize, doc.getSync());
                String organizeVersion = String.valueOf(doc.getOrganizeRev() == null ? 0L : doc.getOrganizeRev());
                researchSnapshot = legalResearchSnapshotFactory.create(
                        doc.getSessionId(), organizeVersion, profile);
                doc.setLegalResearchSnapshot(researchSnapshot);
                candidates = deterministicDisputeCandidateFactory.create(profile, researchSnapshot);
                if (contractIssueCandidateFactory != null && !issueCandidates.isEmpty()) {
                    candidates = contractIssueCandidateFactory.attachFactIds(candidates, issueCandidates);
                }
                if (disputeTitleRenderer != null) {
                    candidates = disputeTitleRenderer.render(candidates);
                }
                candidates = DisputeOutputGuard.guardP04(candidates);
                PaymentPlanConsistencyGate.Projection p04Projection =
                        paymentPlanGate().enforce(candidates, organize);
                List<String> factSeeds = toFactSeedLines(normalized);
                candidates = DisputeQualityGate.structuralRefine(candidates, factSeeds);
                p04Projection = paymentPlanGate().enforce(candidates, organize);
                CaseAnalysisStepTransitionLog.logDisputeP04Completed(doc.getSessionId(), candidates);
                Map<String, Object> meta = paymentLedgerMeta(candidates.size(), p04Projection);
                meta.put("P04_ROOT_CAUSE_PATH", true);
                meta.put("organizeVersion", organizeVersion);
                meta.put("ruleCatalogVersion", researchSnapshot.ruleCatalogVersion());
                meta.put("snapshotId", researchSnapshot.snapshotId());
                meta.put("localMatchMs", researchSnapshot.localMatchMs());
                meta.put("profileTypes", profile.issueTypes().toString());
                meta.put("issueCandidateCount", issueCandidates.size());
                CaseAnalysisNodeRunSupport.succeed(doc, p04RunId, meta);
                scoreP04(doc, p04RunId, issueCandidates, candidates);
                p04RunId = null;
                boolean canonicalPrepared = prepareCanonicalP04(doc, candidates);
                retrievalByDispute = canonicalPrepared
                        ? canonicalIssueAnalysisService.retrievalProjection(doc)
                        : retrievalFromSnapshot(candidates, researchSnapshot);
                persistMergedHits(doc, retrievalByDispute);
                CaseAnalysisStepTransitionLog.logDisputeRetrieval(doc.getSessionId(), retrievalByDispute);
            } else {
                // 工厂优先：规则候选先落地；模型仅合并措辞，不得发明 factIds
                List<CaseDisputeItem> factoryItems = contractIssueCandidateFactory == null
                        ? List.of()
                        : contractIssueCandidateFactory.toDisputeItems(issueCandidates);
                String p04Payload = "争议焦点生成输入（已去重整理，禁止复述全文）：\n"
                        + compiledP04.getPayloadJson();
                if (!issueCandidates.isEmpty()) {
                    p04Payload += "\n【工厂候选约束】仅可对下列 issueCode 做措辞合并，factIds 必须沿用工厂已给出的来源，禁止新增无来源事实："
                            + issueCandidates.stream()
                                    .map(c -> c.issueCode() + "->" + c.factIds())
                                    .reduce((a, b) -> a + "; " + b)
                                    .orElse("");
                }
                String p04Raw = disputeFocusAgent.generateFocus(p04Payload, causeCode, causeName, overlays);
                String p04Json = jsonGate.parseAndValidate(
                        "P04", p04Raw, promptCatalog.outputSchema("P04", causeCode, causeName));
                JsonNode p04Root = objectMapper.readTree(p04Json);
                JsonNode p04Arr = p04Root.has("disputes") ? p04Root.get("disputes") : p04Root;
                candidates = objectMapper.convertValue(p04Arr, new TypeReference<>() {});
                if (candidates == null || candidates.isEmpty()) {
                    if (!factoryItems.isEmpty()) {
                        candidates = factoryItems;
                    } else {
                        throw new IllegalStateException("争议焦点生成结果为空");
                    }
                } else if (contractIssueCandidateFactory != null && !issueCandidates.isEmpty()) {
                    candidates = contractIssueCandidateFactory.mergeModelWording(issueCandidates, candidates);
                }
                candidates = DisputeOutputGuard.guardP04(candidates);
                PaymentPlanConsistencyGate.Projection p04Projection =
                        paymentPlanGate().enforce(candidates, organize);
                List<String> factSeeds = toFactSeedLines(normalized);
                DisputeQualityGate.Result gate = DisputeQualityGate.enforce(candidates, factSeeds);
                if (gate.needsRetry()) {
                    String retryPayload = p04Payload
                            + "\n【质量重试】必须输出至少 "
                            + DisputeQualityGate.MIN_DISPUTES
                            + " 条可区分焦点；禁止仅输出「合同款支付条件是否成就」类过宽总标题；"
                            + "请按验收/付款节点/质保/抗辩等拆条；禁止「质保届满对付款的影响」类派生重叠条；"
                            + "材料含项目方未付等抗辩事由时须单列抗辩焦点。";
                    try {
                        String retryRaw = disputeFocusAgent.generateFocus(retryPayload, causeCode, causeName, overlays);
                        String retryJson = jsonGate.parseAndValidate(
                                "P04", retryRaw, promptCatalog.outputSchema("P04", causeCode, causeName));
                        JsonNode retryRoot = objectMapper.readTree(retryJson);
                        JsonNode retryArr = retryRoot.has("disputes") ? retryRoot.get("disputes") : retryRoot;
                        List<CaseDisputeItem> retried =
                                objectMapper.convertValue(retryArr, new TypeReference<>() {});
                        if (retried != null && !retried.isEmpty()) {
                            candidates = DisputeOutputGuard.guardP04(
                                    contractIssueCandidateFactory != null && !issueCandidates.isEmpty()
                                            ? contractIssueCandidateFactory.mergeModelWording(
                                                    issueCandidates, retried)
                                            : retried);
                        }
                    } catch (Exception ignored) {
                        // 重试失败则继续用首轮结果，后面规则补条
                    }
                    gate = DisputeQualityGate.enforce(candidates, factSeeds);
                    if (gate.needsRetry()) {
                        candidates = DisputeQualityGate.padFromSeeds(candidates, factSeeds);
                        if (recoveryRecorder != null) {
                            recoveryRecorder.record(
                                    doc, "P04", doc.getRetrievalRunId(), "INPUT_QUALITY", "DISPUTE_QUALITY_RETRY",
                                    List.of(com.moonligh.caseanalysis.domain.caseanalysis.model.RecoveryRecord.RecoveryAttempt.of("ORIGINAL", "NEEDS_RETRY"),
                                            com.moonligh.caseanalysis.domain.caseanalysis.model.RecoveryRecord.RecoveryAttempt.of("RULE_RECOVERY", "SUCCESS")),
                                    com.moonligh.caseanalysis.service.caseanalysis.retrieval.RecoveryRecorder.RULE_BASED_OK,
                                    "P04 争点质量门禁后使用规则补条");
                        }
                    }
                }
                candidates = DisputeQualityGate.structuralRefine(candidates, factSeeds);
                if (contractIssueCandidateFactory != null && !issueCandidates.isEmpty()) {
                    candidates = contractIssueCandidateFactory.attachFactIds(candidates, issueCandidates);
                }
                p04Projection = paymentPlanGate().enforce(candidates, organize);
                CaseAnalysisStepTransitionLog.logDisputeP04Completed(doc.getSessionId(), candidates);
                Map<String, Object> p04Meta = paymentLedgerMeta(candidates.size(), p04Projection);
                p04Meta.put("issueCandidateCount", issueCandidates.size());
                CaseAnalysisNodeRunSupport.succeed(doc, p04RunId, p04Meta);
                scoreP04(doc, p04RunId, issueCandidates, candidates);
                p04RunId = null;
                boolean canonicalPrepared = prepareCanonicalP04(doc, candidates);
                if (canonicalPrepared) {
                    retrievalByDispute = canonicalIssueAnalysisService.retrievalProjection(doc);
                } else {
                    freezeRetrievalPlans(doc, candidates);
                    retrievalByDispute = retrieveForDisputes(doc, candidates);
                }
                persistMergedHits(doc, retrievalByDispute);
                CaseAnalysisStepTransitionLog.logDisputeRetrieval(doc.getSessionId(), retrievalByDispute);
            }

            // ---- P05：完善 elaboration ----
            p05RunId = startDisputeRun(doc, "P05");
            if (ctx.getAnalysisRunBudget() != null) {
                CaseAnalysisNodeRunSupport.bindBudget(doc, p05RunId, ctx.getAnalysisRunBudget());
            }
            List<CaseDisputeItem> disputes;
            if (rootCause && p05BatchElaborator != null) {
                ContractIssueProfile profileForP05 = contractIssueProfileBuilder.build(organize, doc.getSync());
                if (sloProperties != null && sloProperties.isStageDeadlineEnabled()) {
                    long disputeCap = Math.max(1_000L, sloProperties.getDisputeTotalMs());
                    long generationCap = Math.max(1_000L, sloProperties.getP05GenerationMs());
                    if (ctx.getAnalysisRunBudget() != null) {
                        long child = ctx.getAnalysisRunBudget().childBudgetMs(
                                disputeCap,
                                com.moonligh.caseanalysis.service.caseanalysis.slo.AnalysisRunBudget.DEFAULT_P11_RESERVE_MS);
                        disputeCap = Math.max(1_000L, Math.min(disputeCap, child));
                        generationCap = Math.max(1_000L, Math.min(generationCap, disputeCap));
                    }
                    long queueMs = Math.min(sloProperties.getP05QueueMs(), disputeCap);
                    long firstTokenMs = Math.min(sloProperties.getP05FirstTokenMs(), disputeCap);
                    var deadline = com.moonligh.caseanalysis.service.caseanalysis.slo.StageDeadline.start(
                            doc.getSessionId() + ":P05",
                            disputeCap,
                            queueMs,
                            firstTokenMs,
                            generationCap);
                    deadline.assertQueueOk();
                    CaseAnalysisNodeRunSupport.mergeMeta(doc, p05RunId, Map.of(
                            "stageDeadlineMs", disputeCap,
                            "p05GenerationBudgetMs", generationCap));
                    com.moonligh.caseanalysis.service.caseanalysis.slo.StageDeadlineContext.bind(deadline);
                }
                com.moonligh.caseanalysis.service.caseanalysis.slo.NodeRunTimingContext.bind(doc, p05RunId);
                try {
                    disputes = p05BatchElaborator.elaborate(
                            profileForP05,
                            researchSnapshot,
                            candidates,
                            causeCode,
                            causeName,
                            overlays,
                            doc.getSessionId());
                } finally {
                    com.moonligh.caseanalysis.service.caseanalysis.slo.NodeRunTimingContext.clear();
                    com.moonligh.caseanalysis.service.caseanalysis.slo.StageDeadlineContext.clear();
                }
                Map<String, Object> batchMeta = new LinkedHashMap<>();
                batchMeta.put("P05_BATCH_CONTRACT_DISPUTES", true);
                batchMeta.putAll(doc.getResearchExecutionMeta() == null
                        ? Map.of() : doc.getResearchExecutionMeta());
                CaseAnalysisNodeRunSupport.mergeMeta(doc, p05RunId, batchMeta);
                disputes = DisputeOutputGuard.guardP05(disputes);
                String analysisFocus = doc.getSync() == null ? null : doc.getSync().getAnalysisFocus();
                disputes = disputeCoverageGuard.ensureLegalCoverage(
                        disputes, analysisFocus, toFactSeedLines(normalized));
            } else {
                disputes = elaborateDisputes(
                        doc, normalized, candidates, retrievalByDispute, causeCode, causeName, overlays, p05RunId);
                if (rootCause && p05OutputValidator != null) {
                    disputes = p05OutputValidator.validateAndRepair(disputes, researchSnapshot);
                }
            }
            disputes = DisputeOutputGuard.guardP05(disputes);
            disputes = disputeCoverageGuard.ensureLegalCoverage(
                    disputes,
                    doc.getSync() == null ? null : doc.getSync().getAnalysisFocus(),
                    toFactSeedLines(normalized));
            PaymentPlanConsistencyGate.Projection p05Projection =
                    paymentPlanGate().enforce(disputes, organize);
            markAllDescriptionsReady(disputes);

            doc.setDisputes(disputes);
            persistMergedHits(doc, retrievalByDispute);
            persistRetrievalAudit(doc, retrievalByDispute, issueCandidates);
            if (canonicalIssueAnalysisService != null && hasCurrentCanonicalLedger(doc)) {
                canonicalIssueAnalysisService.finalizeDisplay(doc, disputes);
                disputes = doc.getDisputes();
            }
            // 根治路径：禁止同步 runPending / enqueuePending；缺法源写入 snapshot.researchGaps
            if (!rootCause) {
                if (statuteResolutionTaskRunner != null) {
                    statuteResolutionTaskRunner.runPending(doc);
                    StatuteResolutionClosureUpdater.refresh(doc);
                }
                if (statuteResolutionRepairScheduler != null) {
                    statuteResolutionRepairScheduler.enqueuePending(doc);
                }
            }
            doc.setStep(CaseAnalysisStepEnum.DISPUTE.getCode());
            doc.setStatus(CaseAnalysisStatusEnum.READY.getCode());
            doc.setErrorMessage(null);
            Map<String, Object> p05Meta = paymentLedgerMeta(disputes.size(), p05Projection);
            if (rootCause) {
                p05Meta.put("P04_ROOT_CAUSE_PATH", true);
                p05Meta.putAll(doc.getResearchExecutionMeta() == null
                        ? Map.of() : doc.getResearchExecutionMeta());
            }
            CaseAnalysisNodeRunSupport.succeed(doc, p05RunId, p05Meta);
            scoreP05(doc, p05RunId);
            p05RunId = null;
            repository.update(doc);
            CaseAnalysisStepTransitionLog.logDisputeCompleted(doc.getSessionId(), disputes);
        } catch (RuntimeException e) {
            failDisputeRuns(doc, p04RunId, p05RunId, e.getMessage());
            throw e;
        } catch (Exception e) {
            failDisputeRuns(doc, p04RunId, p05RunId, e.getMessage());
            throw new IllegalStateException("争议焦点生成失败：" + e.getMessage(), e);
        }
    }

    private void scoreP04(
            CaseAnalysisSessionDocument doc,
            String stepRunId,
            List<IssueCandidate> issueCandidates,
            List<CaseDisputeItem> candidates) {
        if (nodeQualityEvaluationService == null || !StringUtils.hasText(stepRunId)) {
            return;
        }
        List<com.moonligh.caseanalysis.domain.caseanalysis.model.NodeQualityContext.IssueCandidateHook> hooks =
                new ArrayList<>();
        if (issueCandidates != null) {
            for (IssueCandidate c : issueCandidates) {
                if (c == null) {
                    continue;
                }
                hooks.add(com.moonligh.caseanalysis.domain.caseanalysis.model.NodeQualityContext.IssueCandidateHook.builder()
                        .issueCode(c.issueCode())
                        .factIds(c.factIds() == null ? List.of() : List.copyOf(c.factIds()))
                        .priority(c.priority())
                        .build());
            }
        }
        if (hooks.isEmpty() && candidates != null) {
            for (CaseDisputeItem d : candidates) {
                if (d == null) {
                    continue;
                }
                hooks.add(com.moonligh.caseanalysis.domain.caseanalysis.model.NodeQualityContext.IssueCandidateHook.builder()
                        .issueCode(d.getId())
                        .factIds(d.getFactIds() == null ? List.of() : List.copyOf(d.getFactIds()))
                        .priority(d.getPriority())
                        .build());
            }
        }
        var report = nodeQualityEvaluationService.evaluateAndPersist(
                com.moonligh.caseanalysis.domain.caseanalysis.model.NodeQualityContext.builder()
                        .sessionId(doc.getSessionId())
                        .nodeCode("P04")
                        .stepRunId(stepRunId)
                        .runId(doc.getSessionId())
                        .doc(doc)
                        .issueCandidates(hooks)
                        .structuralIncomplete(hooks.isEmpty())
                        .build());
        com.moonligh.caseanalysis.service.caseanalysis.quality.QualitySloBridge.requireQuality(
                qualityEnforcementProperties, report, "P04");
    }

    private void scoreP05(CaseAnalysisSessionDocument doc, String stepRunId) {
        if (nodeQualityEvaluationService == null || !StringUtils.hasText(stepRunId)) {
            return;
        }
        List<String> statuses = new ArrayList<>();
        if (doc.getRetrievalClosures() != null) {
            for (RetrievalClosureRecord r : doc.getRetrievalClosures()) {
                if (r != null && StringUtils.hasText(r.getClosureStatus())) {
                    statuses.add(r.getClosureStatus());
                }
            }
        }
        var report = nodeQualityEvaluationService.evaluateAndPersist(
                com.moonligh.caseanalysis.domain.caseanalysis.model.NodeQualityContext.builder()
                        .sessionId(doc.getSessionId())
                        .nodeCode("P05")
                        .stepRunId(stepRunId)
                        .runId(doc.getSessionId())
                        .doc(doc)
                        .retrievalClosureStatuses(statuses)
                        .hasUnverifiedCitation(false)
                        .structuralIncomplete(false)
                        .build());
        // NO_DATA / legitimate empty 由 P05QualityEvaluator 按 schema 完整给分；BLOCK 仅在未通过时中断
        com.moonligh.caseanalysis.service.caseanalysis.quality.QualitySloBridge.requireQuality(
                qualityEnforcementProperties, report, "P05");
    }

    private static void failDisputeRuns(
            CaseAnalysisSessionDocument doc, String p04RunId, String p05RunId, String message) {
        if (p05RunId != null) {
            CaseAnalysisNodeRunSupport.fail(doc, p05RunId, "DISPUTE_FAILED", message);
        } else if (p04RunId != null) {
            CaseAnalysisNodeRunSupport.fail(doc, p04RunId, "DISPUTE_FAILED", message);
        }
    }

    /** 兼容直接 new / Mockito @InjectMocks 的旧调用；Spring 运行时始终注入单例编译器。 */
    private CaseContextCompiler compiler() {
        return contextCompiler == null ? new CaseContextCompiler(objectMapper) : contextCompiler;
    }

    private PaymentPlanConsistencyGate paymentPlanGate() {
        return paymentPlanConsistencyGate == null ? new PaymentPlanConsistencyGate() : paymentPlanConsistencyGate;
    }

    private static Map<String, Object> paymentLedgerMeta(
            int count, PaymentPlanConsistencyGate.Projection projection) {
        Map<String, Object> meta = new LinkedHashMap<>();
        meta.put("count", count);
        meta.put("paymentLedgerProjection", projection.applied() ? "APPLIED" : "SKIPPED");
        meta.put("staleAssertionCount", projection.staleAssertionCount());
        meta.put("phaseCount", projection.phaseCount());
        meta.put("factProjectionIssue", projection.applied() ? "FACT_PROJECTION_STALE" : "");
        return meta;
    }

    private boolean useRootCausePath() {
        return p04RootCauseProperties != null
                && p04RootCauseProperties.isRootCausePathEnabled()
                && contractIssueProfileBuilder != null
                && legalResearchSnapshotFactory != null
                && deterministicDisputeCandidateFactory != null;
    }

    /** 将本地法源快照投影为 P05 兼容的 retrievalByDispute，零 MCP。 */
    private List<Map<String, Object>> retrievalFromSnapshot(
            List<CaseDisputeItem> candidates, LegalResearchSnapshot snapshot) {
        List<DocumentPanelItem> statutes = new ArrayList<>();
        if (snapshot != null && snapshot.citations() != null) {
            for (AuthorityCitation c : snapshot.citations()) {
                if (c == null || c.level() == null || !c.level().name().startsWith("A_")) {
                    continue;
                }
                DocumentPanelItem item = new DocumentPanelItem();
                item.setName(c.authorityName());
                item.setArticleNo(c.articleNo());
                item.setContent(c.articleText());
                item.setExplanation(c.citationText());
                item.setEffectiveness("法律");
                item.setTimeliness("现行有效");
                item.setRetrievalHitId(c.articleId());
                statutes.add(item);
            }
        }
        List<Map<String, Object>> rows = new ArrayList<>();
        if (candidates == null) {
            return rows;
        }
        for (CaseDisputeItem dispute : candidates) {
            Map<String, Object> row = new LinkedHashMap<>();
            row.put("disputeId", dispute.getId());
            row.put("title", dispute.getTitle());
            row.put("statutes", statutes);
            row.put("cases", List.of());
            row.put("source", "LEGAL_RESEARCH_SNAPSHOT");
            rows.add(row);
        }
        return rows;
    }

    /** 只记录按需取证的来源与定位，不把完整 FactPack 回填进模型上下文。 */
    private void attachEvidenceTrace(CaseAnalysisSessionDocument doc, String runId, String node, String query) {
        if (evidenceResolverRegistry == null || doc == null || !StringUtils.hasText(doc.getSessionId())) return;
        EvidenceRequest request = new EvidenceRequest();
        request.setSessionId(doc.getSessionId()); request.setNodeCode(node); request.setTraceId(runId);
        request.setQuery(query); request.setLimit(2);
        List<ToolEvidence> evidence = evidenceResolverRegistry.resolveAll(request);
        List<Map<String, Object>> trace = evidence.stream().map(e -> Map.<String, Object>of(
                "toolType", e.getToolType(), "toolName", e.getToolName(), "sourceId", e.getSourceId(),
                "locator", e.getLocator(), "factIds", e.getFactIds())).toList();
        CaseAnalysisNodeRunSupport.mergeMeta(doc, runId, Map.of("toolEvidence", trace));
    }

    /**
     * 单条争议焦点：检索 → P05 阐述；合并 hits 回 session 缓存。
     */
    public CaseDisputeItem elaborateSingle(CaseAnalysisSessionDocument doc, CaseDisputeItem focus) {
        if (doc.getOrganize() == null) {
            throw new IllegalArgumentException("请先完成案情梳理");
        }
        if (focus == null) {
            throw new IllegalArgumentException("争议焦点不能为空");
        }
        try {
            CaseOrganizeSnapshot organize = doc.getOrganize();
            String causeCode = organize.getCauseCode();
            String causeName = organize.getCauseOfAction();
            List<String> overlays = scenarioCapabilityRegistry.overlays(doc.getKnowledgeGraph(), "P05");
            NormalizedOrganize normalized = organizeNormalizer.normalize(organize);
            List<CaseDisputeItem> candidates = List.of(focus);
            if (useRootCausePath() && doc.getLegalResearchSnapshot() != null && p05BatchElaborator != null) {
                ContractIssueProfile profile = contractIssueProfileBuilder.build(organize, doc.getSync());
                List<CaseDisputeItem> elaborated = p05BatchElaborator.elaborate(
                        profile,
                        doc.getLegalResearchSnapshot(),
                        candidates,
                        causeCode,
                        causeName,
                        overlays,
                        doc.getSessionId());
                return elaborated.isEmpty() ? focus : elaborated.get(0);
            }
            freezeRetrievalPlans(doc, candidates);
            List<Map<String, Object>> retrievalByDispute = retrieveForDisputes(doc, candidates);
            List<CaseDisputeItem> elaborated =
                    elaborateDisputes(doc, normalized, candidates, retrievalByDispute, causeCode, causeName, overlays, null);
            mergeRetrievalHitsIntoDoc(doc, retrievalByDispute, false);
            return elaborated.isEmpty() ? focus : elaborated.get(0);
        } catch (RuntimeException e) {
            throw e;
        } catch (Exception e) {
            throw new IllegalStateException("单条争议阐述失败：" + e.getMessage(), e);
        }
    }

    private List<CaseDisputeItem> elaborateDisputes(
            CaseAnalysisSessionDocument doc,
            NormalizedOrganize normalized,
            List<CaseDisputeItem> candidates,
            List<Map<String, Object>> retrievalByDispute,
            String causeCode,
            String causeName,
            List<String> overlays,
            String p05RunId)
            throws Exception {
        if (candidates == null || candidates.isEmpty()) {
            return List.of();
        }
        List<CaseDisputeItem> elaborated = new ArrayList<>(Collections.nCopies(candidates.size(), null));
        int parallelism = Math.max(1, Math.min(candidates.size(), pkuLawProperties.getRetrieveParallelism()));
        ExecutorService pool = Executors.newFixedThreadPool(parallelism, r -> {
            Thread t = new Thread(r, "p05-elaborate");
            t.setDaemon(true);
            return t;
        });
        try {
            List<CompletableFuture<Void>> futures = new ArrayList<>();
            for (int i = 0; i < candidates.size(); i++) {
                int idx = i;
                CaseDisputeItem focus = candidates.get(i);
                futures.add(CompletableFuture.runAsync(() -> {
                    try {
                        CaseDisputeItem one = elaborateOne(
                                doc, normalized, focus, retrievalByDispute,
                                causeCode, causeName, overlays, p05RunId);
                        synchronized (elaborated) {
                            elaborated.set(idx, one);
                        }
                    } catch (RuntimeException e) {
                        throw e;
                    } catch (Exception e) {
                        throw new CompletionException(e);
                    }
                }, pool));
            }
            CompletableFuture.allOf(futures.toArray(CompletableFuture[]::new))
                    .get(Math.max(120, 90L * candidates.size()), TimeUnit.SECONDS);
        } catch (TimeoutException e) {
            CaseAnalysisInvocationLog.stageWithSession(
                    doc.getSessionId(), "P05", "TimeoutPartial",
                    "elapsedBudget=" + Math.max(120, 90L * candidates.size()) + "s candidates=" + candidates.size());
        } catch (ExecutionException e) {
            Throwable cause = e.getCause();
            if (cause instanceof CompletionException && cause.getCause() != null) {
                cause = cause.getCause();
            }
            if (cause instanceof RuntimeException re) {
                throw re;
            }
            throw new Exception(cause == null ? e.getMessage() : cause.getMessage(), cause);
        } finally {
            pool.shutdown();
            try {
                if (!pool.awaitTermination(30, TimeUnit.SECONDS)) {
                    pool.shutdownNow();
                }
            } catch (InterruptedException ie) {
                pool.shutdownNow();
                Thread.currentThread().interrupt();
            }
        }
        List<CaseDisputeItem> disputes = new ArrayList<>();
        for (CaseDisputeItem item : elaborated) {
            if (item != null) {
                disputes.add(item);
            }
        }
        disputes = DisputeElaborateFallback.resolve(candidates, disputes);
        mergeRetrievalQuery(candidates, disputes);
        disputes = DisputeOutputGuard.guardP05(disputes);
        String analysisFocus = doc.getSync() == null ? null : doc.getSync().getAnalysisFocus();
        List<String> factSeeds = toFactSeedLines(normalized);
        disputes = disputeCoverageGuard.ensureLegalCoverage(disputes, analysisFocus, factSeeds);
        return disputes;
    }

    /** 单争点切片：只带该焦点的事实与检索，编译超预算仍失败。 */
    private CaseDisputeItem elaborateOne(
            CaseAnalysisSessionDocument doc,
            NormalizedOrganize normalized,
            CaseDisputeItem focus,
            List<Map<String, Object>> retrievalByDispute,
            String causeCode,
            String causeName,
            List<String> overlays,
            String p05RunId)
            throws Exception {
        List<CaseDisputeItem> single = List.of(focus);
        String p05Payload = stageProjector.projectDisputeElaborateJson(
                normalized, single, verifiedRetrievalForP05(retrievalByDispute), objectMapper, doc.getOrganize());
        var compiledP05 = compiler().compileP05(doc, p05Payload);
        p05Payload = compiledP05.getPayloadJson();
        if (p05RunId != null) {
            String sliceId = StringUtils.hasText(focus.getId()) ? focus.getId() : focus.getTitle();
            synchronized (doc) {
                CaseAnalysisNodeRunSupport.mergeMeta(
                        doc, p05RunId, Map.of("contextManifest-" + sliceId, compiledP05.getManifest()));
            }
            attachEvidenceTrace(doc, p05RunId, "P05", focus.getRetrievalQuery());
        }
        CaseAnalysisInvocationLog.stageWithSession(
                doc.getSessionId(), "P05", "ContextManifest", String.valueOf(compiledP05.getManifest()));
        String p05Raw = disputeFocusAgent.elaborateFocus(p05Payload, causeCode, causeName, overlays);
        String p05Json = jsonGate.parseAndValidate(
                "P05", p05Raw, promptCatalog.outputSchema("P05", causeCode, causeName));
        JsonNode p05Root = objectMapper.readTree(p05Json);
        JsonNode p05Arr = p05Root.has("disputes") ? p05Root.get("disputes") : p05Root;
        List<CaseDisputeItem> disputes =
                objectMapper.convertValue(p05Arr, new TypeReference<>() {});
        int p05Count = disputes == null ? 0 : disputes.size();
        if (DisputeElaborateFallback.shouldFallback(1, p05Count)) {
            try {
                String retryP05Payload = p05Payload
                        + "\n【质量重试】必须对输入的这个争议焦点输出一条 elaboration，禁止空数组。";
                String retryRaw =
                        disputeFocusAgent.elaborateFocus(retryP05Payload, causeCode, causeName, overlays);
                String retryJson = jsonGate.parseAndValidate(
                        "P05", retryRaw, promptCatalog.outputSchema("P05", causeCode, causeName));
                JsonNode retryRoot = objectMapper.readTree(retryJson);
                JsonNode retryArr =
                        retryRoot.has("disputes") ? retryRoot.get("disputes") : retryRoot;
                List<CaseDisputeItem> retried =
                        objectMapper.convertValue(retryArr, new TypeReference<>() {});
                if (retried != null && !retried.isEmpty()) {
                    disputes = retried;
                }
            } catch (Exception ignored) {
                // 重试失败则走 resolve 回落
            }
        }
        List<CaseDisputeItem> resolved = DisputeElaborateFallback.resolve(single, disputes);
        return resolved.isEmpty() ? focus : resolved.get(0);
    }

    private static void markAllDescriptionsReady(List<CaseDisputeItem> disputes) {
        if (disputes == null) {
            return;
        }
        for (CaseDisputeItem item : disputes) {
            if (item == null) {
                continue;
            }
            item.setDescriptionStatus("READY");
            item.setDescriptionMessage(null);
            item.setActiveRunId(null);
        }
    }

    /**
     * 调用 MCP 前生成并冻结 retrievalRunId / planId。后续 retrieve 必须消费这份计划。
     */
    private void freezeRetrievalPlans(CaseAnalysisSessionDocument doc, List<CaseDisputeItem> candidates) {
        String runId = StringUtils.hasText(doc.getRetrievalRunId())
                ? doc.getRetrievalRunId()
                : UUID.randomUUID().toString().replace("-", "");
        doc.setRetrievalRunId(runId);
        if (legalRetrievalPlanner == null || candidates == null) {
            return;
        }
        List<LegalRetrievalPlan> plans = new ArrayList<>();
        for (int i = 0; i < candidates.size(); i++) {
            CaseDisputeItem item = candidates.get(i);
            try {
                plans.add(legalRetrievalPlanner.plan(doc, item, runId, i));
            } catch (RuntimeException e) {
                LegalRetrievalPlan fallback = new LegalRetrievalPlan();
                fallback.setIssueType("GENERAL_CONTRACT");
                fallback.setStatuteQuery(item.getTitle() == null ? "合同争议" : item.getTitle());
                fallback.setCaseQuery(fallback.getStatuteQuery());
                fallback.setMode("RULE_RECOVERY");
                fallback.setValidationStatus("RULE_RECOVERY");
                LegalRetrievalPlanner.applyIssueIdentity(fallback, item, runId, i);
                LegalRetrievalPlanValidator.capToBudget(fallback);
                plans.add(fallback);
            }
        }
        doc.setRetrievalPlans(plans);
    }

    /**
     * 焦点检索：按 composer 法规/类案 query 对去重 + 有界并行；命中按焦点回填。
     */
    private List<Map<String, Object>> retrieveForDisputes(
            CaseAnalysisSessionDocument doc, List<CaseDisputeItem> candidates) {
        List<Map<String, Object>> rows = new ArrayList<>();
        if (candidates == null || candidates.isEmpty()) {
            return rows;
        }
        Map<String, CaseDisputeItem> disputeByKey = new LinkedHashMap<>();
        for (CaseDisputeItem item : candidates) {
            String key = legalRetrievalTools.dedupeKey(doc, item);
            disputeByKey.putIfAbsent(key, item);
        }
        Map<String, LegalRetrievalTools.RetrievalHits> hitsByKey = new LinkedHashMap<>();
        List<String> keys = new ArrayList<>(disputeByKey.keySet());
        int maxKeys = Math.max(1, pkuLawProperties.getCaseQueryMaxDisputes());
        if (keys.size() > maxKeys) {
            CaseAnalysisInvocationLog.stageWithSession(
                    doc.getSessionId(),
                    "③争议焦点",
                    "检索键截断",
                    "uniqueKeys=" + keys.size() + " keep=" + maxKeys);
            keys = new ArrayList<>(keys.subList(0, maxKeys));
        }
        int parallelism = Math.max(1, Math.min(keys.size(), pkuLawProperties.getRetrieveParallelism()));
        ExecutorService pool = Executors.newFixedThreadPool(parallelism, r -> {
            Thread t = new Thread(r, "dispute-retrieve");
            t.setDaemon(true);
            return t;
        });
        try {
            List<CompletableFuture<Void>> futures = new ArrayList<>();
            for (String key : keys) {
                futures.add(CompletableFuture.runAsync(() -> {
                    CaseDisputeItem dispute = disputeByKey.get(key);
                    LegalRetrievalTools.RetrievalHits hits =
                            legalRetrievalTools.retrieve(doc, dispute, "both");
                    synchronized (hitsByKey) {
                        hitsByKey.put(key, hits);
                    }
                }, pool));
            }
            CompletableFuture.allOf(futures.toArray(CompletableFuture[]::new))
                    .get(Math.max(60, 45L * keys.size()), TimeUnit.SECONDS);
        } catch (Exception e) {
            CaseAnalysisInvocationLog.stageWithSession(
                    doc.getSessionId(), "③争议焦点", "检索并行异常", e.getMessage());
        } finally {
            pool.shutdownNow();
        }
        // 未检索的争点复用已检索命中的并集，避免再打 MCP。
        LegalRetrievalTools.RetrievalHits sharedFallback = mergeHits(hitsByKey.values());
        LegalRetrievalTools.RetrievalHits empty =
                sharedFallback == null
                        ? new LegalRetrievalTools.RetrievalHits(null, "", "", List.of(), List.of(), 0, 0L)
                        : sharedFallback;
        for (CaseDisputeItem item : candidates) {
            String key = legalRetrievalTools.dedupeKey(doc, item);
            LegalRetrievalTools.RetrievalHits hits = hitsByKey.getOrDefault(key, empty);
            Map<String, Object> hitsMap = new LinkedHashMap<>();
            hitsMap.put("statutes", toHitMaps(hits.statutes()));
            hitsMap.put("cases", toHitMaps(hits.cases()));
            Map<String, Object> row = new LinkedHashMap<>();
            row.put("id", item.getId());
            row.put("title", item.getTitle());
            row.put("query", hits.statuteQuery());
            row.put("caseQuery", hits.caseQuery());
            row.put("plan", hits.plan());
            row.put("mcpCalls", hits.mcpCalls());
            row.put("elapsedMs", hits.elapsedMs());
            row.put("invocations", hits.invocations());
            row.put("hits", hitsMap);
            rows.add(row);
        }
        return rows;
    }

    /**
     * 将 P04 的检索意图和闭环状态随会话持久化。结果层、P06/P07 与前端只消费
     * 这份快照，避免重新拼 query 后无法解释某一争点为何没有具体条文。
     */
    @SuppressWarnings("unchecked")
    private void persistRetrievalAudit(
            CaseAnalysisSessionDocument doc,
            List<Map<String, Object>> retrievalByDispute,
            List<IssueCandidate> issueCandidates) {
        String runId = StringUtils.hasText(doc.getRetrievalRunId())
                ? doc.getRetrievalRunId()
                : "unfrozen-run";
        List<LegalRetrievalPlan> frozen = doc.getRetrievalPlans() == null ? List.of() : doc.getRetrievalPlans();
        List<LegalRetrievalPlan> plans = new ArrayList<>();
        List<RetrievalClosureRecord> closures = new ArrayList<>();
        List<StatuteResolutionTask> resolutionTasks = new ArrayList<>();
        List<McpInvocationRecord> invocations = new ArrayList<>();
        if (doc.getMcpInvocationRecords() != null) {
            invocations.addAll(doc.getMcpInvocationRecords());
        }
        for (int i = 0; retrievalByDispute != null && i < retrievalByDispute.size(); i++) {
            Map<String, Object> row = retrievalByDispute.get(i);
            if (row == null) continue;
            String issueId = String.valueOf(row.getOrDefault(
                    "id", row.getOrDefault("disputeId", "issue-" + i)));
            LegalRetrievalPlan plan = row.get("plan") instanceof LegalRetrievalPlan value
                    ? value
                    : (i < frozen.size() ? frozen.get(i) : new LegalRetrievalPlan());
            if (!StringUtils.hasText(plan.getPlanId())) {
                plan.setPlanId(runId + ":plan:" + issueId + ":" + i);
            }
            plan.setIssueId(issueId);
            if (!StringUtils.hasText(plan.getIssueTitle())) plan.setIssueTitle(String.valueOf(row.getOrDefault("title", "")));
            plan.setRetrievalRunId(runId);
            if (!StringUtils.hasText(plan.getStatuteQuery())) plan.setStatuteQuery(String.valueOf(row.getOrDefault("query", "")));
            if (!StringUtils.hasText(plan.getCaseQuery())) plan.setCaseQuery(String.valueOf(row.getOrDefault("caseQuery", "")));
            if (!StringUtils.hasText(plan.getMode())) plan.setMode("RULE_TEMPLATE");
            plan.setNeedsExactArticle(true);
            plans.add(plan);
            if (row.get("invocations") instanceof List<?> list) {
                for (Object o : list) {
                    if (o instanceof McpInvocationRecord record) {
                        record.setRetrievalRunId(runId);
                        record.setPlanId(plan.getPlanId());
                        record.setIssueId(issueId);
                        invocations.add(record);
                    }
                }
            }

            Map<String, Object> hitMap = row.get("hits") instanceof Map<?, ?> map
                    ? (Map<String, Object>) map : Map.of();
            List<DocumentPanelItem> statutes = extractPanelItems(hitMap.get("statutes"));
            if (statutes.isEmpty()) {
                statutes = extractPanelItems(row.get("statutes"));
            }
            List<DocumentPanelItem> cases = extractPanelItems(hitMap.get("cases"));
            if (cases.isEmpty()) {
                cases = extractPanelItems(row.get("cases"));
            }

            IssueCandidate issue = matchIssueCandidate(issueId, issueCandidates, i);
            RetrievalClosureRecord closure;
            if (retrievalClosureService != null && issue != null) {
                RetrievalClosure resolved = retrievalClosureService.resolve(
                        issue, RetrievalClosureService.RetrievalSnapshot.of(runId, statutes, cases));
                closure = retrievalClosureService.toRecord(issue, resolved, plan.getPlanId(), runId);
                // 审计字段保留候选规模（含未验证），冻结命中只在 candidateHitIds/closureStatus
                closure.setStatuteCandidates(statutes.size());
                closure.setCaseCandidates(cases.size());
                if (!resolved.allowsCitation()) {
                    // 未 CLOSED 时清空可引用 hit，防止下游误用未验证来源
                    closure.setCandidateHitIds(List.of());
                    closure.setVerifiedArticles(0);
                    if (resolved.status()
                            == com.moonligh.caseanalysis.service.caseanalysis.retrieval.RetrievalClosureStatus
                                    .NO_ANALOGOUS_CASE) {
                        closure.setAuditableCases(0);
                    }
                } else {
                    closure.setVerifiedArticles(resolved.frozenStatutes().size());
                    closure.setAuditableCases(resolved.frozenCases().size());
                }
            } else {
                int verified = LawApplyHitFilter.filterVerifiedStatutes(statutes).size();
                int auditableCases = LawApplyHitFilter.filterCases(cases).size();
                closure = new RetrievalClosureRecord();
                closure.setPlanId(plan.getPlanId());
                closure.setIssueId(issueId);
                closure.setRetrievalRunId(runId);
                closure.setStatuteCandidates(statutes.size());
                closure.setCaseCandidates(cases.size());
                closure.setVerifiedArticles(verified);
                closure.setAuditableCases(auditableCases);
                List<String> hitIds = new ArrayList<>();
                for (DocumentPanelItem s : LawApplyHitFilter.filterVerifiedStatutes(statutes)) {
                    if (s != null && StringUtils.hasText(s.getRetrievalHitId())) hitIds.add(s.getRetrievalHitId());
                }
                for (DocumentPanelItem c : LawApplyHitFilter.filterCases(cases)) {
                    if (c != null && StringUtils.hasText(c.getRetrievalHitId())) hitIds.add(c.getRetrievalHitId());
                }
                closure.setCandidateHitIds(hitIds);
                closure.setStatuteStatus(verified > 0
                        ? com.moonligh.caseanalysis.service.caseanalysis.retrieval.RetrievalHitLifecycle.SNAPSHOT_FROZEN
                                .name()
                        : (statutes.isEmpty()
                                ? "EMPTY"
                                : com.moonligh.caseanalysis.service.caseanalysis.retrieval.RetrievalHitLifecycle
                                        .NO_CITABLE_LAW
                                        .name()));
                closure.setCaseStatus(auditableCases > 0 ? "CASE_HITS_RESOLVED"
                        : (cases.isEmpty() ? "EMPTY" : "CASE_UNRESOLVED"));
                if (verified > 0 || auditableCases > 0) {
                    closure.setClosureStatus("CLOSED");
                    closure.setLifecycleStatus(
                            com.moonligh.caseanalysis.service.caseanalysis.retrieval.RetrievalHitLifecycle.SNAPSHOT_FROZEN
                                    .name());
                } else if (statutes.isEmpty() && !cases.isEmpty()) {
                    closure.setClosureStatus("NO_ANALOGOUS_CASE");
                    closure.setLifecycleStatus(
                            com.moonligh.caseanalysis.service.caseanalysis.retrieval.RetrievalHitLifecycle.NO_ANALOGOUS_CASE
                                    .name());
                } else {
                    closure.setClosureStatus("NO_CITABLE_LAW");
                    closure.setLifecycleStatus(
                            com.moonligh.caseanalysis.service.caseanalysis.retrieval.RetrievalHitLifecycle.NO_CITABLE_LAW
                                    .name());
                }
                if (!statutes.isEmpty() && verified == 0) {
                    closure.getUnresolvedReasons().add("NO_VERIFIED_ARTICLE: 候选法规未同时具备条号、原文与现行时效；需补全后精确取条");
                }
                if (!cases.isEmpty() && auditableCases == 0) {
                    closure.getUnresolvedReasons().add("NO_AUDITABLE_CASE: 候选案例缺案号、法院、日期或裁判摘要");
                }
            }
            closures.add(closure);
            for (int candidateIndex = 0; candidateIndex < statutes.size(); candidateIndex++) {
                DocumentPanelItem candidate = statutes.get(candidateIndex);
                if (candidate == null || LawApplyHitFilter.filterVerifiedStatutes(List.of(candidate)).size() == 1) continue;
                StatuteResolutionTask task = new StatuteResolutionTask();
                task.setTaskId(runId + ":law-task:" + i + ":" + candidateIndex);
                task.setRetrievalRunId(runId);
                task.setPlanId(plan.getPlanId());
                task.setIssueId(issueId);
                task.setIssueTitle(plan.getIssueTitle());
                task.setStatuteQuery(plan.getStatuteQuery());
                task.setCandidateHitId(StringUtils.hasText(candidate.getRetrievalHitId())
                        ? candidate.getRetrievalHitId() : runId + ":candidate:" + candidateIndex);
                task.setLawName(candidate.getName());
                task.setArticleNo(candidate.getArticleNo());
                task.setEffectiveness("法律");
                task.setIdempotencyKey(StatuteCandidateNormalizer.idempotencyKey(
                        runId, candidate.getName(), candidate.getArticleNo(), plan.getPlanId()));
                task.setAttempt(0);
                task.setMaxAttempts(2);
                task.setLastTool("search_article");
                task.setState(!StringUtils.hasText(candidate.getName()) ? "BUSINESS_UNRESOLVED"
                        : (!StringUtils.hasText(candidate.getArticleNo()) ? "ARTICLE_NUMBER_MISSING" : "EXACT_ARTICLE_PENDING"));
                task.setLastErrorCode(!StringUtils.hasText(candidate.getName()) ? "NO_LAW_TITLE"
                        : (!StringUtils.hasText(candidate.getArticleNo()) ? "NO_ARTICLE_NUMBER" : "ARTICLE_CONTENT_EMPTY"));
                task.setCreatedAt(LocalDateTime.now());
                task.setUpdatedAt(task.getCreatedAt());
                resolutionTasks.add(task);
            }
        }
        doc.setRetrievalRunId(runId);
        doc.setRetrievalPlans(plans.isEmpty() ? frozen : plans);
        doc.setRetrievalClosures(closures);
        doc.setStatuteResolutionTasks(resolutionTasks);
        doc.setMcpInvocationRecords(invocations);
    }

    private List<DocumentPanelItem> extractPanelItems(Object raw) {
        if (!(raw instanceof List<?> values) || values.isEmpty()) {
            return List.of();
        }
        List<DocumentPanelItem> out = new ArrayList<>();
        for (Object v : values) {
            if (v instanceof DocumentPanelItem item) {
                out.add(item);
            } else if (v instanceof Map<?, ?>) {
                out.add(objectMapper.convertValue(v, DocumentPanelItem.class));
            }
        }
        return out;
    }

    /** P05 receives only frozen, independently validated authority hits. */
    @SuppressWarnings("unchecked")
    private List<Map<String, Object>> verifiedRetrievalForP05(List<Map<String, Object>> rows) {
        List<Map<String, Object>> verified = new ArrayList<>();
        for (Map<String, Object> row : rows == null ? List.<Map<String, Object>>of() : rows) {
            if (row == null) continue;
            Map<String, Object> copy = new LinkedHashMap<>(row);
            Object rawHits = row.get("hits");
            if (rawHits instanceof Map<?, ?> hitMap) {
                List<DocumentPanelItem> statutes =
                        LawApplyHitFilter.filterVerifiedStatutes(extractPanelItems(hitMap.get("statutes")));
                List<DocumentPanelItem> cases =
                        LawApplyHitFilter.filterCases(extractPanelItems(hitMap.get("cases")));
                Map<String, Object> hits = new LinkedHashMap<>();
                hits.put("statutes", toHitMaps(statutes));
                hits.put("cases", toHitMaps(cases));
                copy.put("hits", hits);
            }
            verified.add(copy);
        }
        return verified;
    }

    private static boolean hasCurrentCanonicalLedger(CaseAnalysisSessionDocument doc) {
        if (doc == null || doc.getOrganize() == null
                || doc.getOrganize().getElements() == null
                || doc.getOrganize().getElements().isEmpty()) {
            return false;
        }
        String current = String.valueOf(doc.getFactRevision() == null ? 0L : doc.getFactRevision());
        return current.equals(doc.getOrganize().getLedgerFactRevision());
    }

    private boolean prepareCanonicalP04(
            CaseAnalysisSessionDocument doc, List<CaseDisputeItem> candidates) {
        if (canonicalIssueAnalysisService != null && hasCurrentCanonicalLedger(doc)) {
            canonicalIssueAnalysisService.prepareP04(doc, candidates);
            doc.setDisputes(candidates);
            canonicalIssueAnalysisService.executeResearch(doc);
            return true;
        }
        if (!explicitLegacyCompatibility(doc)) {
            throw new IllegalStateException("P03_NOT_READY: current canonical ledger is required by P04");
        }
        if (doc.getCanonicalWarnings() == null) doc.setCanonicalWarnings(new ArrayList<>());
        if (!doc.getCanonicalWarnings().contains("LEGACY_CANONICAL_COMPATIBILITY")) {
            doc.getCanonicalWarnings().add("LEGACY_CANONICAL_COMPATIBILITY");
        }
        return false;
    }

    private static boolean explicitLegacyCompatibility(CaseAnalysisSessionDocument doc) {
        return doc != null
                && doc.getRuntimeVersion() != null
                && Boolean.TRUE.equals(doc.getRuntimeVersion().get("legacyCanonicalCompatibility"));
    }

    private static IssueCandidate matchIssueCandidate(
            String issueId, List<IssueCandidate> issueCandidates, int index) {
        if (issueCandidates == null || issueCandidates.isEmpty()) {
            return null;
        }
        if (StringUtils.hasText(issueId)) {
            for (IssueCandidate c : issueCandidates) {
                if (c != null && issueId.contains(c.issueCode())) {
                    return c;
                }
            }
        }
        if (index >= 0 && index < issueCandidates.size()) {
            return issueCandidates.get(index);
        }
        return issueCandidates.get(0);
    }

    private static LegalRetrievalTools.RetrievalHits mergeHits(
            java.util.Collection<LegalRetrievalTools.RetrievalHits> values) {
        if (values == null || values.isEmpty()) {
            return null;
        }
        Map<String, DocumentPanelItem> statutes = new LinkedHashMap<>();
        Map<String, DocumentPanelItem> cases = new LinkedHashMap<>();
        String statuteQ = "";
        String caseQ = "";
        for (LegalRetrievalTools.RetrievalHits hits : values) {
            if (hits == null) {
                continue;
            }
            if (!StringUtils.hasText(statuteQ) && StringUtils.hasText(hits.statuteQuery())) {
                statuteQ = hits.statuteQuery();
            }
            if (!StringUtils.hasText(caseQ) && StringUtils.hasText(hits.caseQuery())) {
                caseQ = hits.caseQuery();
            }
            if (hits.statutes() != null) {
                for (DocumentPanelItem item : hits.statutes()) {
                    if (item != null) {
                        statutes.putIfAbsent(statuteKey(item), item);
                    }
                }
            }
            if (hits.cases() != null) {
                for (DocumentPanelItem item : hits.cases()) {
                    if (item != null) {
                        cases.putIfAbsent(caseKey(item), item);
                    }
                }
            }
        }
        return new LegalRetrievalTools.RetrievalHits(
                null, statuteQ, caseQ, new ArrayList<>(statutes.values()), new ArrayList<>(cases.values()), 0, 0L);
    }

    private List<Map<String, Object>> toHitMaps(List<DocumentPanelItem> items) {
        if (items == null || items.isEmpty()) {
            return List.of();
        }
        List<Map<String, Object>> out = new ArrayList<>();
        for (DocumentPanelItem item : items) {
            if (item == null) {
                continue;
            }
            out.add(objectMapper.convertValue(item, new TypeReference<Map<String, Object>>() {}));
        }
        return out;
    }

    @SuppressWarnings("unchecked")
    private void persistMergedHits(CaseAnalysisSessionDocument doc, List<Map<String, Object>> retrievalByDispute) {
        mergeRetrievalHitsIntoDoc(doc, retrievalByDispute, true);
    }

    @SuppressWarnings("unchecked")
    private void mergeRetrievalHitsIntoDoc(
            CaseAnalysisSessionDocument doc, List<Map<String, Object>> retrievalByDispute, boolean replace) {
        Map<String, DocumentPanelItem> statutes = new LinkedHashMap<>();
        Map<String, DocumentPanelItem> cases = new LinkedHashMap<>();
        if (!replace) {
            if (doc.getStatuteHits() != null) {
                for (DocumentPanelItem item : doc.getStatuteHits()) {
                    if (item != null) {
                        statutes.putIfAbsent(statuteKey(item), item);
                    }
                }
            }
            if (doc.getCaseHits() != null) {
                for (DocumentPanelItem item : doc.getCaseHits()) {
                    if (item != null) {
                        cases.putIfAbsent(caseKey(item), item);
                    }
                }
            }
        }
        if (retrievalByDispute != null) {
            for (Map<String, Object> row : retrievalByDispute) {
                Object hitsObj = row.get("hits");
                if (!(hitsObj instanceof Map<?, ?> hitsMap)) {
                    continue;
                }
                Object s = hitsMap.get("statutes");
                Object c = hitsMap.get("cases");
                if (s instanceof List<?> list) {
                    for (Object o : list) {
                        DocumentPanelItem item = toPanelItem(o);
                        if (item != null) {
                            statutes.putIfAbsent(statuteKey(item), item);
                        }
                    }
                }
                if (c instanceof List<?> list) {
                    for (Object o : list) {
                        DocumentPanelItem item = toPanelItem(o);
                        if (item != null) {
                            cases.putIfAbsent(caseKey(item), item);
                        }
                    }
                }
            }
        }
        doc.setStatuteHits(new ArrayList<>(statutes.values()));
        doc.setCaseHits(new ArrayList<>(cases.values()));
        if (!StringUtils.hasText(doc.getRetrievalRunId())) {
            doc.setRetrievalRunId(UUID.randomUUID().toString().replace("-", ""));
        }
        com.moonligh.caseanalysis.service.caseanalysis.quality.RetrievalHitIdAssigner.assignStatutes(
                doc.getStatuteHits(), doc.getRetrievalRunId());
        com.moonligh.caseanalysis.service.caseanalysis.quality.RetrievalHitIdAssigner.assignCases(
                doc.getCaseHits(), doc.getRetrievalRunId());
    }

    private DocumentPanelItem toPanelItem(Object o) {
        if (o == null) {
            return null;
        }
        if (o instanceof DocumentPanelItem item) {
            return item;
        }
        try {
            return objectMapper.convertValue(o, DocumentPanelItem.class);
        } catch (Exception e) {
            return null;
        }
    }

    private static String statuteKey(DocumentPanelItem item) {
        return safe(item.getName()) + "|" + safe(item.getArticleNo()) + "|" + prefix(item.getContent(), 40);
    }

    private static String caseKey(DocumentPanelItem item) {
        if (StringUtils.hasText(item.getCaseNo())) {
            return "n:" + item.getCaseNo().trim();
        }
        return "t:" + safe(item.getTitle()) + "|" + prefix(item.getSummary(), 40);
    }

    private static String safe(String s) {
        return s == null ? "" : s.trim();
    }

    private static String prefix(String s, int n) {
        if (!StringUtils.hasText(s)) {
            return "";
        }
        return s.length() <= n ? s : s.substring(0, n);
    }

    /** 把编号事实要点收成种子行，供质量门禁规则补条。 */
    private static List<String> toFactSeedLines(NormalizedOrganize normalized) {
        List<String> out = new ArrayList<>();
        if (normalized == null || normalized.getFactBullets() == null) {
            return out;
        }
        for (FactBullet b : normalized.getFactBullets()) {
            if (b == null) {
                continue;
            }
            String id = b.getId() == null ? "" : b.getId().trim();
            String text = b.getText() == null ? "" : b.getText().trim();
            if (!StringUtils.hasText(text)) {
                continue;
            }
            out.add(StringUtils.hasText(id) ? id + " " + text : text);
        }
        return out;
    }

    /** P05 若漏写 retrievalQuery，从 P04 候选回填。 */
    private static void mergeRetrievalQuery(List<CaseDisputeItem> candidates, List<CaseDisputeItem> disputes) {
        Map<String, String> byId = new LinkedHashMap<>();
        Map<String, String> byTitle = new LinkedHashMap<>();
        for (CaseDisputeItem c : candidates) {
            if (StringUtils.hasText(c.getId()) && StringUtils.hasText(c.getRetrievalQuery())) {
                byId.put(c.getId(), c.getRetrievalQuery());
            }
            if (StringUtils.hasText(c.getTitle()) && StringUtils.hasText(c.getRetrievalQuery())) {
                byTitle.put(c.getTitle(), c.getRetrievalQuery());
            }
        }
        for (CaseDisputeItem d : disputes) {
            CaseDisputeItem source = candidates.stream()
                    .filter(c -> c != null && ((StringUtils.hasText(d.getId()) && d.getId().equals(c.getId()))
                            || (StringUtils.hasText(d.getTitle()) && d.getTitle().equals(c.getTitle()))))
                    .findFirst().orElse(null);
            if (!StringUtils.hasText(d.getRetrievalQuery())) {
                if (StringUtils.hasText(d.getId()) && byId.containsKey(d.getId())) {
                    d.setRetrievalQuery(byId.get(d.getId()));
                } else if (StringUtils.hasText(d.getTitle()) && byTitle.containsKey(d.getTitle())) {
                    d.setRetrievalQuery(byTitle.get(d.getTitle()));
                }
            }
            if (source != null) {
                d.setCanonicalIssueId(source.getCanonicalIssueId());
                d.setIssueCode(source.getIssueCode());
                d.setFactIds(new ArrayList<>(source.getFactIds() == null ? List.of() : source.getFactIds()));
                d.setPaymentPhaseNos(new ArrayList<>(
                        source.getPaymentPhaseNos() == null ? List.of() : source.getPaymentPhaseNos()));
                d.setOpenConditions(new ArrayList<>(
                        source.getOpenConditions() == null ? List.of() : source.getOpenConditions()));
                if (!StringUtils.hasText(d.getFactBasis())) d.setFactBasis(source.getFactBasis());
                if (!StringUtils.hasText(d.getDisputeType())) d.setDisputeType(source.getDisputeType());
                if (d.getPriority() == null) d.setPriority(source.getPriority());
            }
        }
    }
}
