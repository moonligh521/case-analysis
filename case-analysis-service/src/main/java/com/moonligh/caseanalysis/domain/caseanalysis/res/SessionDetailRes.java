package com.moonligh.caseanalysis.domain.caseanalysis.res;

import com.moonligh.caseanalysis.domain.caseanalysis.model.CaseAnalysisResults;
import com.moonligh.caseanalysis.domain.caseanalysis.model.CaseDisputeItem;
import com.moonligh.caseanalysis.domain.caseanalysis.model.CaseGuardResult;
import com.moonligh.caseanalysis.domain.caseanalysis.model.CaseOrganizeSnapshot;
import com.moonligh.caseanalysis.domain.caseanalysis.model.CaseSyncSnapshot;
import com.moonligh.caseanalysis.domain.caseanalysis.model.NodeRunRecord;
import com.moonligh.caseanalysis.domain.caseanalysis.model.ResultTabMeta;
import com.moonligh.caseanalysis.domain.caseanalysis.enterprise.CaseKnowledgeGraph;
import com.moonligh.caseanalysis.domain.document.res.AttachmentUploadRes;
import com.moonligh.caseanalysis.material.CaseMaterialFactSet;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import lombok.Data;

/**
 * 案情分析会话详情响应（恢复工作台）。
 */
@Data
public class SessionDetailRes {
    /** 当前 draft/save 响应是否为 actionId 幂等重放。 */
    private Boolean draftIdempotentReplay;

    /** 会话 id */
    private String sessionId;

    /** 展示标题 */
    private String title;

    /** 当前步骤：1 同步 / 2 梳理 / 3 焦点 / 4 成果 */
    private Integer step;

    /** 会话状态：1 就绪 / 2 进行中 / 3 失败 / 4 完成 */
    private Integer status;

    /** 同步案情快照 */
    private CaseSyncSnapshot sync;

    /** 证据附件（含 OCR 识别原文），打开历史时与生成页一致 */
    private List<AttachmentUploadRes> attachments = new ArrayList<>();

    /** 案情梳理快照 */
    private CaseOrganizeSnapshot organize;

    /** 企业版统一案情知识图谱：新前端以此作为事实、要件和待核项的唯一读取模型。 */
    private CaseKnowledgeGraph knowledgeGraph;

    /** 争议焦点列表 */
    private List<CaseDisputeItem> disputes = new ArrayList<>();

    /** 五类分析成果 */
    private CaseAnalysisResults results;

    /** 当前成果版本号 */
    private Integer resultVersion;

    /** 待晋升成果版本号（重分析进行中） */
    private Integer pendingResultVersion;

    /** 各 Tab 生成元数据：judgment / lawApply / opinion / evidence / extend */
    private Map<String, ResultTabMeta> resultsMeta = new LinkedHashMap<>();

    /** 晋升前备份的成果快照 */
    private CaseAnalysisResults previousResults;

    /** 待晋升成果快照（重分析进行中） */
    private CaseAnalysisResults pendingResults;

    /** 待晋升各 Tab 生成元数据 */
    private Map<String, ResultTabMeta> pendingResultsMeta = new LinkedHashMap<>();

    /** AI 节点运行记录 */
    private List<NodeRunRecord> nodeRuns = new ArrayList<>();

    /** 当前 RUNNING 节点摘要（供进度展示） */
    private List<NodeRunRecord> activeRuns = new ArrayList<>();

    /** 质检结果 */
    private CaseGuardResult guard;

    /** 最近失败原因 */
    private String errorMessage;

    /** P11 触发的有界上游修复状态，供工作台展示并避免用户重复点击。 */
    private String upstreamRepairStatus;

    /** IDLE | RUNNING | REPAIRING | TERMINAL */
    private String executionStatus;

    /** 当前统一推进动作的占用信息；前端据此区分本动作与其他动作。 */
    private String nextStepActionId;
    private String nextStepAction;
    private String nextStepActionStatus;
    private String nextStepRunId;

    /** 当前普通写动作；EXTERNAL_APPLIED/EXTERNAL_PREPARED 表示跨库 checkpoint 等待会话 finalize。 */
    private String writeActionId;
    private String writeActionType;
    private String writeActionRevisionLayer;
    private Long writeActionExpectedRevision;
    private String writeActionStatus;
    private String writeActionError;
    private String asyncJobId;
    private String asyncJobType;
    private String asyncJobStatus;
    private String asyncJobLastError;

    /** DRAFT | ANALYZING | DONE | BLOCKED | FAILED */
    private String businessStatus;

    /** 当前活跃 repair job（摘要） */
    private com.moonligh.caseanalysis.domain.caseanalysis.model.CaseAnalysisRepairJob activeRepairJob;

    /** 最近定向修复任务（含终态根因），便于 BLOCKED 会话直接定位。 */
    private List<com.moonligh.caseanalysis.domain.caseanalysis.model.CaseAnalysisRepairJob> repairJobs = new ArrayList<>();

    /** 创建时间 */
    private LocalDateTime createdAt;

    /** 最近更新时间 */
    private LocalDateTime updatedAt;

    /** 重分析失败保留旧版时的提示（如 KEEP_OLD） */
    private String resultsPromoteMessage;

    /** 成果是否相对最新梳理/焦点过期（律师 3.2） */
    private Boolean resultsStale;

    /** 梳理版本 */
    private Long organizeRev;

    /** 焦点版本 */
    private Long disputeRev;

    /** STEP1_NEXT 使用的输入层 revision。 */
    private Long inputRevision;

    /** STEP2_NEXT 使用的事实层 revision。 */
    private Long factRevision;

    /** STEP3_NEXT 使用的争点层 revision。 */
    private Long issueRevision;

    /** 成果绑定梳理版本 */
    private Long resultsOrganizeRev;

    /** 成果绑定焦点版本 */
    private Long resultsDisputeRev;

    /** 最近成果检索 runId */
    private String retrievalRunId;

    /** Task4 canonical P04/P05 collections for Task7 frontend consumption. */
    private List<com.moonligh.caseanalysis.domain.caseanalysis.ledger.AnalysisIssue> analysisIssues = new ArrayList<>();
    private List<com.moonligh.caseanalysis.domain.caseanalysis.ledger.ResearchQuestion> researchQuestions = new ArrayList<>();
    private List<com.moonligh.caseanalysis.domain.caseanalysis.ledger.AuthorityRef> authorityRefs = new ArrayList<>();
    private List<com.moonligh.caseanalysis.domain.caseanalysis.ledger.IssueConclusion> issueConclusions = new ArrayList<>();
    private Map<String, Object> canonicalSummary = new LinkedHashMap<>();
    private List<String> canonicalWarnings = new ArrayList<>();

    /** 逐争点检索计划与闭环状态，供结果页解释 query、候选和未完成原因。 */
    private List<com.moonligh.caseanalysis.domain.caseanalysis.model.LegalRetrievalPlan> retrievalPlans = new ArrayList<>();
    private List<com.moonligh.caseanalysis.domain.caseanalysis.model.RetrievalClosureRecord> retrievalClosures = new ArrayList<>();
    private List<com.moonligh.caseanalysis.domain.caseanalysis.model.StatuteResolutionTask> statuteResolutionTasks = new ArrayList<>();
    private List<com.moonligh.caseanalysis.domain.caseanalysis.model.RecoveryRecord> recoveryRecords = new ArrayList<>();
    private List<com.moonligh.caseanalysis.domain.caseanalysis.model.McpInvocationRecord> mcpInvocationRecords = new ArrayList<>();
    private List<RetrievalTraceRes> retrievalTrace = new ArrayList<>();

    /** 结果生成时冻结的证据及其版本；前端不得以活动附件替代。 */
    private com.moonligh.caseanalysis.domain.caseanalysis.model.EvidenceSnapshot evidenceSnapshot;
    private List<com.moonligh.caseanalysis.domain.caseanalysis.model.ClaimItem> claimLedger = new ArrayList<>();
    /** P08 服务端诉请/期款摘要；前端直接渲染，模型不得覆盖。 */
    private Map<String, Object> claimLedgerSummary = new LinkedHashMap<>();
    private List<com.moonligh.caseanalysis.domain.caseanalysis.model.PartyResolution> partyResolutions = new ArrayList<>();
    private List<com.moonligh.caseanalysis.domain.caseanalysis.model.FactItem> factLedger = new ArrayList<>();
    private List<com.moonligh.caseanalysis.domain.caseanalysis.model.ExportOutboxRecord> exportOutbox = new ArrayList<>();
    /** nodeRuns 聚合指标：P50/P95、取消与失败计数。 */
    private Map<String, Object> nodeRunMetrics = new LinkedHashMap<>();

    /** 争议阶段缓存的法规命中数（复用观测） */
    private Integer statuteHitCount;

    /** 争议阶段缓存的案例命中数 */
    private Integer caseHitCount;

    /** 是否需补充专项法源研究（非普通合同争点）。 */
    private Boolean specialResearchRequired;

    /** 专项研究任务 id（若已创建）。 */
    private String specialResearchTaskId;

    /** 当前法源研究快照 id。 */
    private String legalResearchSnapshotId;

    /**
     * 页面质检展示态：OK / NEED_EVIDENCE / NEED_EXACT_STATUTE / NEED_IDENTITY_VERIFY / NEED_HUMAN_REVIEW。
     * 不把内部 repair 伪装成处理中。
     */
    private String qualityStatus;

    /** 阶段/节点时序摘要（queue/firstToken/generation）。 */
    private Map<String, Object> timing = new LinkedHashMap<>();

    /**
     * 设计 §10：节点级 quality / timing / context 投影。
     * SUCCEEDED ≠ quality PASSED，前端须分别读取 status 与 quality.status。
     */
    private List<Map<String, Object>> nodeDetails = new ArrayList<>();

    /** P11 后可发布；发布按钮只读此字段。 */
    private Boolean publishable;

    /** 最终阻断原因码。 */
    private String blockedCode;

    /** 前置阻断节点。 */
    private String blockedNode;

    /** 会话终态。 */
    private String terminalStatus;

    /** 当前人工任务 id。 */
    private java.util.List<String> manualTaskIds = new java.util.ArrayList<>();

    /** 主体同一性核验任务。 */
    private java.util.List<com.moonligh.caseanalysis.domain.caseanalysis.model.PartyIdentityVerificationTask>
            partyIdentityTasks = new java.util.ArrayList<>();

    /** 材料补证任务。 */
    private java.util.List<com.moonligh.caseanalysis.domain.caseanalysis.model.EvidenceSupplementTask>
            evidenceSupplementTasks = new java.util.ArrayList<>();

    /** 运行版本快照：buildRevision / feature flags / enforcement mode。 */
    private Map<String, Object> runtimeVersion = new LinkedHashMap<>();

    /** MANUAL_VERIFY_REQUIRED | ANALYSIS_COMPLETED | … */
    private String nextAction;

    /** 是否允许启动下游实体结论。 */
    private Boolean mayRunDownstream;

    /** FULL_DELIVERY | EVIDENCE_DIAGNOSTIC */
    private String pipelineMode;

    /** 结构化准入决策。 */
    private com.moonligh.caseanalysis.domain.caseanalysis.model.P03AdmissionDecision admission;

    /** 完成人工任务后的重试指引。 */
    private String retryEndpoint;

    /**
     * 第 1 步 P02 页段原子事实视图。冻结 pack 优先，否则读 live CaseMaterialFactSet。
     * 禁止用 knowledgeGraph / factLedger / organize 填充。
     */
    private String p02Readiness;
    private List<CaseMaterialFactSet.CaseMaterialFact> materialFacts = new ArrayList<>();
    private List<CaseMaterialFactSet.CaseMaterialConflict> materialConflicts = new ArrayList<>();
    private List<String> missingThemes = new ArrayList<>();
    private List<String> p02Warnings = new ArrayList<>();

    private String tenantId;
    private String matterId;
    private com.moonligh.caseanalysis.domain.caseanalysis.support.FactCoverageReport factCoverageReport;
    private java.util.List<com.moonligh.caseanalysis.domain.caseanalysis.support.ClaimSupportContract> claimSupportContracts =
            new java.util.ArrayList<>();
}
