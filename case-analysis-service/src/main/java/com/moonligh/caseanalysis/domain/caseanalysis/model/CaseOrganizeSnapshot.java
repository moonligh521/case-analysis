package com.moonligh.caseanalysis.domain.caseanalysis.model;

import java.util.ArrayList;
import java.util.List;
import lombok.Data;

/**
 * 案情梳理步骤快照。
 */
@Data
public class CaseOrganizeSnapshot {

    /** 原告列表 */
    private List<String> plaintiffs = new ArrayList<>();

    /** 被告列表 */
    private List<String> defendants = new ArrayList<>();

    /** 第三人列表 */
    private List<String> thirdParties = new ArrayList<>();

    /** 案由（必须为案由库正式名称） */
    private String causeOfAction;

    /** 案由库 code */
    private String causeCode;

    /** 案由库 id */
    private Long causeId;

    /** 案由完整路径 */
    private String causeFullPath;

    /** 案由匹配状态：MATCHED / EVIDENCE_CORRECTED / UNMATCHED / USER_CONFIRMED */
    private String causeMatchStatus;

    /** 事实要点列表（兼容层；新逻辑以 caseFacts 为准） */
    private List<String> facts = new ArrayList<>();

    /** 结构化案件事实主数据；为空时由 CaseFactBridge 从 facts 迁移生成。 */
    private List<CaseFact> caseFacts = new ArrayList<>();

    /** 合同付款计划；合同类案件由 P03 提取，供 P04–P10 逐期分析。 */
    private List<ContractPaymentPhase> paymentPhases = new ArrayList<>();

    /** P03 的唯一权威待确认清单。 */
    private List<PendingCheck> pendingCheckItems = new ArrayList<>();

    /**
     * 仅为旧 API/旧缓存兼容，永远由 pendingCheckItems 投影生成。
     * @deprecated 新业务代码请读写 pendingCheckItems。
     */
    private List<String> pendingChecks = new ArrayList<>();

    /**
     * 信息缺失及对分析影响（律师 2.2）。
     * 元素建议：{item, impact}
     */
    private List<java.util.Map<String, Object>> gaps = new ArrayList<>();

    /** 场景路由主类型：CONTRACT / TORT / MIXED / UNRESOLVED。 */
    private String scenarioType;
    /** 命中的场景能力包列表，支持混合案件。 */
    private List<String> scenarioTypes = new ArrayList<>();
    /** 路由置信度；低置信或混合时要求人工确认。 */
    private Double scenarioConfidence;
    private Boolean scenarioConfirmationRequired;
    private String scenarioRouteReason;

    /** 由场景 Profile 生成的法律要件槽位，供人工确认、争点和检索复用。 */
    private List<CaseElementSlot> elementSlots = new ArrayList<>();

    /** P03 canonical Fact→Proposition ledger; legacy consumers must not replace it. */
    private List<com.moonligh.caseanalysis.domain.caseanalysis.ledger.AnalysisProposition> propositions =
            new ArrayList<>();

    /** P03 canonical Proposition→Element ledger; elementSlots is only its migration projection. */
    private List<com.moonligh.caseanalysis.domain.caseanalysis.ledger.AnalysisElement> elements =
            new ArrayList<>();

    /** Fact revision to which both canonical ledgers are bound. */
    private String ledgerFactRevision;

    /** Visible deterministic rule-pack resolution notices. */
    private List<String> rulePackNotices = new ArrayList<>();

    /** 仅用户明确提出或人工确认的请求。 */
    private List<String> claims = new ArrayList<>();

    /** AI 建议的可选请求，默认不进入 P04/P11 主张。 */
    private List<SuggestedClaim> suggestedClaims = new ArrayList<>();

    /** NORMAL | CACHE_HIT | DEGRADED_EVIDENCE_GAP */
    private String organizeMode;

    /** 降级原因码，如 P03_LLM_TIMEOUT */
    private String degradeReason;

    /** 模型归纳的争点摘要 */
    private String disputeSummary;

    /** P03 就绪码：READY / PARTY_IDENTITY_PENDING / PAYMENT_PHASE_INCOMPLETE / CRITICAL_FACTS_MISSING */
    private String readinessCode;

    /** 就绪说明（律师可见）。 */
    private String readinessMessage;

    /** 是否允许自动启动 P04–P10。 */
    private Boolean canRunDownstream;

    /** FULL_DELIVERY | EVIDENCE_DIAGNOSTIC */
    private String pipelineMode;

    /** 结构化准入决策（冗余快照，便于导出）。 */
    private P03AdmissionDecision admissionDecision;

    /** 必需事实闭环列表。 */
    private List<FactClosure> factClosures = new ArrayList<>();
}
