package com.moonligh.caseanalysis.infra.caseanalysis;

import com.moonligh.caseanalysis.domain.caseanalysis.model.CaseAnalysisResults;
import com.moonligh.caseanalysis.domain.caseanalysis.model.CaseDisputeItem;
import com.moonligh.caseanalysis.domain.caseanalysis.model.CaseGuardResult;
import com.moonligh.caseanalysis.domain.caseanalysis.model.CaseOrganizeSnapshot;
import com.moonligh.caseanalysis.domain.caseanalysis.model.CaseSyncSnapshot;
import com.moonligh.caseanalysis.domain.caseanalysis.model.NodeRunRecord;
import com.moonligh.caseanalysis.domain.caseanalysis.model.ResultTabMeta;
import com.moonligh.caseanalysis.domain.caseanalysis.enterprise.CaseKnowledgeGraph;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * 案情分析会话快照（MySQL 表 legal_case_analysis_session）。
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class CaseAnalysisSessionDocument {

    /** 会话主键 */
    private String sessionId;

    /** 租户（服务入口从认证上下文写入，忽略客户端传入） */
    private String tenantId;

    /** Matter 工作空间；历史可读可为 legacy:{sessionId}，新写入禁止该格式 */
    private String matterId;

    /** P03 事实覆盖报告（只读派生，不替代 organize 真源） */
    private com.moonligh.caseanalysis.domain.caseanalysis.support.FactCoverageReport factCoverageReport;

    /** P05/P11 命题支持契约 */
    private java.util.List<com.moonligh.caseanalysis.domain.caseanalysis.support.ClaimSupportContract> claimSupportContracts;

    /** 列表展示标题 */
    private String title;

    /** 当前步骤：1 同步 / 2 梳理 / 3 焦点 / 4 成果 */
    private Integer step;

    /** 会话状态：1 就绪 / 2 进行中 / 3 失败 / 4 完成 */
    private Integer status;

    /** 同步案情快照 */
    private CaseSyncSnapshot sync;

    /** 案情梳理快照 */
    private CaseOrganizeSnapshot organize;

    /** 企业级统一案件知识模型；新前端和后续能力包以此为主。 */
    private CaseKnowledgeGraph knowledgeGraph;

    /** 争议焦点列表 */
    @Builder.Default
    private List<CaseDisputeItem> disputes = new ArrayList<>();

    /** 五类分析成果 */
    private CaseAnalysisResults results;

    /** 当前成果版本号 */
    private Integer resultVersion;

    /** 待晋升成果版本号（重分析进行中） */
    private Integer pendingResultVersion;

    /** 各 Tab 生成元数据：judgment / lawApply / opinion / evidence / extend */
    @Builder.Default
    private Map<String, ResultTabMeta> resultsMeta = new LinkedHashMap<>();

    /** 晋升前备份的成果快照 */
    private CaseAnalysisResults previousResults;

    /** 待晋升成果快照（重分析进行中） */
    private CaseAnalysisResults pendingResults;

    /** 待晋升各 Tab 生成元数据 */
    @Builder.Default
    private Map<String, ResultTabMeta> pendingResultsMeta = new LinkedHashMap<>();

    /** AI 节点运行记录（环形保留最近 50） */
    @Builder.Default
    private List<NodeRunRecord> nodeRuns = new ArrayList<>();

    /** 质检结果 */
    private CaseGuardResult guard;

    /** 梳理确认版本（改 organize 自增；律师 3.2） */
    private Long organizeRev;

    /** 焦点确认版本（改 disputes 自增；律师 3.2/3.3） */
    private Long disputeRev;

    /** 用户输入层 revision；STEP1_NEXT 必须精确匹配。 */
    @Builder.Default
    private Long inputRevision = 0L;

    /** STEP1_NEXT 冻结的独立 P03 输入；确认/轮询不得提前写入。 */
    private com.moonligh.caseanalysis.domain.caseanalysis.model.StandaloneInputPack standaloneInputPack;

    /** 事实层 revision；STEP2_NEXT 必须精确匹配。 */
    @Builder.Default
    private Long factRevision = 0L;

    /** 争点层 revision；STEP3_NEXT 必须精确匹配。 */
    @Builder.Default
    private Long issueRevision = 0L;

    /** 最近一次 nextStep 原子 claim，阻止同一层 revision 被不同 actionId 重复启动。 */
    private String nextStepActionId;
    private Long nextStepActionRevision;
    private com.moonligh.caseanalysis.domain.caseanalysis.enums.CaseAnalysisNextStepAction nextStepAction;
    private String nextStepActionStatus;
    private String nextStepRunId;
    private Long nextStepClaimedAtMs;

    /** Durable non-next-step mutation claim projected into detail for reconciliation. */
    private String writeActionId;
    private String writeActionType;
    private String writeActionRevisionLayer;
    private Long writeActionExpectedRevision;
    private String writeActionStatus;
    private String writeActionError;

    /** Persisted async outbox for result-generation kickoff and restart recovery. */
    private String asyncJobId;
    private String asyncJobType;
    private String asyncJobStatus;
    private Integer asyncJobTab;
    private String asyncJobNextStepActionId;
    private Long asyncJobLeaseUntilMs;
    private String asyncJobLastError;

    /** 最近一次已提交 draft save；用于同 actionId 的幂等重放。 */
    private String lastDraftActionId;
    private Integer lastDraftStep;
    private Long lastDraftExpectedRevision;

    /** 成果绑定的梳理版本；不匹配则视为过期 */
    private Long resultsOrganizeRev;

    /** 成果绑定的焦点版本 */
    private Long resultsDisputeRev;

    /** 最近一次成果检索 runId（时间戳或 UUID） */
    private String retrievalRunId;

    /** 本次结果绑定的统一证据快照。 */
    private com.moonligh.caseanalysis.domain.caseanalysis.model.EvidenceSnapshot evidenceSnapshot;

    /** 用户诉请、已证实金额和待补证据的独立账本。 */
    @Builder.Default
    private List<com.moonligh.caseanalysis.domain.caseanalysis.model.ClaimItem> claimLedger = new ArrayList<>();

    /** 跨合同、附件和页面的主体映射。 */
    @Builder.Default
    private List<com.moonligh.caseanalysis.domain.caseanalysis.model.PartyResolution> partyResolutions = new ArrayList<>();

    /** 主体同一性人工核验任务（不得用全链自动 repair 替代）。 */
    @Builder.Default
    private List<com.moonligh.caseanalysis.domain.caseanalysis.model.PartyIdentityVerificationTask> partyIdentityTasks =
            new ArrayList<>();

    /** 规范化原子事实账本，供 P03 去重与 P11 冲突检查。 */
    @Builder.Default
    private List<com.moonligh.caseanalysis.domain.caseanalysis.model.FactItem> factLedger = new ArrayList<>();

    /** P04 的逐争点检索计划；用于结果展示与成果层复用。 */
    @Builder.Default
    private List<com.moonligh.caseanalysis.domain.caseanalysis.model.LegalRetrievalPlan> retrievalPlans = new ArrayList<>();

    /** P04 根治法源研究快照（本地目录构建，正常路径零在线 MCP）。 */
    private com.moonligh.caseanalysis.service.caseanalysis.authority.LegalResearchSnapshot legalResearchSnapshot;

    /** 专项法源研究任务元数据（不得自动改写已冻结快照）。 */
    private java.util.Map<String, Object> specialResearchMeta;

    /** 会话创建时冻结的运行版本（buildRevision / feature flags）。 */
    private java.util.Map<String, Object> runtimeVersion;

    /** P04 检索闭环审计；未闭环项必须带原因，不允许被笼统 fallback 掩盖。 */
    @Builder.Default
    private List<com.moonligh.caseanalysis.domain.caseanalysis.model.RetrievalClosureRecord> retrievalClosures = new ArrayList<>();

    /** 尚未成为可引用条文的法规候选及其精确取条进度。 */
    @Builder.Default
    private List<com.moonligh.caseanalysis.domain.caseanalysis.model.StatuteResolutionTask> statuteResolutionTasks = new ArrayList<>();

    @Builder.Default
    private List<com.moonligh.caseanalysis.domain.caseanalysis.model.RecoveryRecord> recoveryRecords = new ArrayList<>();

    @Builder.Default
    private List<com.moonligh.caseanalysis.domain.caseanalysis.model.McpInvocationRecord> mcpInvocationRecords = new ArrayList<>();

    /** 争议阶段合并后的法规命中（供成果层复用，避免重复 MCP） */
    @Builder.Default
    private List<com.moonligh.caseanalysis.domain.document.res.DocumentPanelItem> statuteHits = new ArrayList<>();

    /** 争议阶段合并后的案例命中 */
    @Builder.Default
    private List<com.moonligh.caseanalysis.domain.document.res.DocumentPanelItem> caseHits = new ArrayList<>();

    /** P04 canonical issue ledger, bound to current issueRevision. */
    @Builder.Default
    private List<com.moonligh.caseanalysis.domain.caseanalysis.ledger.AnalysisIssue> analysisIssues = new ArrayList<>();

    /** P04 de-duplicated legal research questions. */
    @Builder.Default
    private List<com.moonligh.caseanalysis.domain.caseanalysis.ledger.ResearchQuestion> researchQuestions =
            new ArrayList<>();

    /** Per-RQ authority audit rows; only VERIFIED rows may be consumed by P05. */
    @Builder.Default
    private List<com.moonligh.caseanalysis.domain.caseanalysis.ledger.AuthorityRef> authorityRefs = new ArrayList<>();

    /** P05's single authoritative structured reasoning snapshot per issue. */
    @Builder.Default
    private List<com.moonligh.caseanalysis.domain.caseanalysis.ledger.IssueConclusion> issueConclusions =
            new ArrayList<>();

    /** P09 proposition-specific evidence matrix derived from the current P05 snapshot. */
    @Builder.Default
    private List<com.moonligh.caseanalysis.domain.caseanalysis.ledger.EvidenceMatrixRow> evidenceMatrix =
            new ArrayList<>();

    /** issueRevision used by the persisted P06-P10 deterministic projection. */
    private String resultProjectionRevision;

    /** Explicit per-tab projection failures; non-empty means publication must remain blocked. */
    @Builder.Default
    private Map<String, String> resultProjectionFailures = new LinkedHashMap<>();

    /** Successful deterministic tabs for the current issueRevision. */
    @Builder.Default
    private java.util.Set<String> resultProjectionCompletedTabs = new java.util.LinkedHashSet<>();

    @Builder.Default
    private Map<String, com.moonligh.caseanalysis.domain.caseanalysis.ledger.ResearchExecutionCacheEntry>
            researchExecutionCache = new LinkedHashMap<>();
    @Builder.Default
    private Map<String, Object> researchExecutionMeta = new LinkedHashMap<>();
    @Builder.Default
    private List<String> canonicalWarnings = new ArrayList<>();

    /**
     * 裁判预测专用的同院样本快照。与法律适用类案分池，成果重跑直接复用，
     * 焦点/案情变更时由 clearDownstream 失效，避免重复消耗 MCP 积分。
     */
    @Builder.Default
    private List<com.moonligh.caseanalysis.domain.document.res.DocumentPanelItem> judgmentCaseHits = new ArrayList<>();

    /** 本次同步引用的附件 id，供 token 汇总反查材料识别消耗 */
    @Builder.Default
    private List<String> attachmentIds = new ArrayList<>();

    /** 重分析 KEEP_OLD 时给前端的提示文案 */
    private String resultsPromoteMessage;

    /** 最近失败原因 */
    private String errorMessage;
    /** P11 上游修复已尝试的事实键，防止 P11→P03 无限循环。 */
    @Builder.Default
    private java.util.Set<String> upstreamRepairAttemptedKeys = new java.util.LinkedHashSet<>();
    private String upstreamRepairStatus;

    /** IDLE | RUNNING | REPAIRING | TERMINAL */
    private String executionStatus;

    /** 活跃 repair job id；无则为 null。 */
    private String activeRepairJobId;

    @Builder.Default
    private List<com.moonligh.caseanalysis.domain.caseanalysis.model.CaseAnalysisRepairJob> repairJobs = new ArrayList<>();

    /** 导出任务的持久化 Outbox；避免上传失败后用户只能重新生成全部成果。 */
    @Builder.Default
    private List<com.moonligh.caseanalysis.domain.caseanalysis.model.ExportOutboxRecord> exportOutbox = new ArrayList<>();

    /** 乐观锁版本（与 MySQL row_version 同步）。 */
    private Integer rowVersion;

    /** 各 Tab 当前 revision（展示读 sanitizedPayload）。 */
    @Builder.Default
    private Map<String, com.moonligh.caseanalysis.domain.caseanalysis.model.ResultTabRevision> resultTabRevisions =
            new LinkedHashMap<>();

    /** P11 后可发布标记（与 legal_case_analysis_run.publishable 对齐；OBSERVE 仍计算）。 */
    private Boolean publishable;

    /** 最终阻断原因码：BLOCKED_TIMEOUT / BLOCKED_QUALITY / MANUAL_VERIFY_REQUIRED 等。 */
    private String blockedCode;

    /** 前置阻断节点，如 P03。 */
    private String blockedNode;

    /** 会话终态：MANUAL_VERIFY_REQUIRED / EVIDENCE_REQUIRED / ANALYSIS_COMPLETED 等。 */
    private String terminalStatus;

    /** FULL_DELIVERY | EVIDENCE_DIAGNOSTIC */
    private String pipelineMode;

    /** 结构化准入（会话级投影）。 */
    private com.moonligh.caseanalysis.domain.caseanalysis.model.P03AdmissionDecision admissionDecision;

    /** 当前需人工处理的任务 id（主体核验 + 补证）。 */
    @Builder.Default
    private List<String> manualTaskIds = new ArrayList<>();

    /** 按类别拆分的材料补证任务。 */
    @Builder.Default
    private List<com.moonligh.caseanalysis.domain.caseanalysis.model.EvidenceSupplementTask> evidenceSupplementTasks =
            new ArrayList<>();

    /** DRAFT | BLOCKED | PUBLISHED — 与 publishable 同步，前端展示用。 */
    private String publishStatus;

    /**
     * P02 成功后启动的全局分析预算墙钟起点（epoch ms）。P01 不得写入。
     * 用于进程重启后恢复 {@code AnalysisRunBudget}。
     */
    private Long analysisBudgetStartedAtMs;

    /** 创建时间 */
    private LocalDateTime createdAt;

    /** 最近更新时间 */
    private LocalDateTime updatedAt;
}
