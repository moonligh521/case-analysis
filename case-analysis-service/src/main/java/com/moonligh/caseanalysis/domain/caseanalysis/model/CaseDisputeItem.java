package com.moonligh.caseanalysis.domain.caseanalysis.model;

import lombok.Data;

/**
 * 单条争议焦点。
 */
@Data
public class CaseDisputeItem {

    /** 焦点唯一标识 */
    private String id;

    /** 焦点标题 */
    private String title;

    /** FACT | LAW | PROCEDURE（律师 4.1） */
    private String disputeType;

    /** 事实依据要点（P04 产出，P05 可参考；对外可忽略） */
    private String factBasis;

    /** 焦点阐述 */
    private String elaboration;

    /** 检索查询文本 */
    private String retrievalQuery;

    /**
     * P05 批量结构化法源引用（articleId 或 authorityId/articleId）。
     * 必须属于 LegalResearchSnapshot 白名单且为 A_PRIMARY。
     */
    private java.util.List<String> authorityRefs = new java.util.ArrayList<>();

    /** 领域争点码，如 PAYMENT_DUE；由 ContractIssueCandidateFactory 写入。 */
    private String issueCode;

    /** Canonical AnalysisIssue id；展示 id 继续保持稳定，不得被 canonical 投影覆盖。 */
    private String canonicalIssueId;

    /** IssueConclusion 的只读展示投影，不得反向成为结构化结论事实源。 */
    private String conclusionType;
    private java.util.List<String> conclusionConditions = new java.util.ArrayList<>();
    private java.util.List<String> conclusionNextActions = new java.util.ArrayList<>();
    private java.util.Map<String, String> partyArguments = new java.util.LinkedHashMap<>();
    private java.util.List<String> counterAuthorityRefs = new java.util.ArrayList<>();
    /** Canonical edit command used by saveDisputes: UPSERT / DISABLE / MERGE. */
    private String canonicalOperation;
    private java.util.List<String> mergeSourceCanonicalIssueIds = new java.util.ArrayList<>();

    /** 锚定的 P03 事实 id；模型不得发明无来源 factIds。 */
    private java.util.List<String> factIds = new java.util.ArrayList<>();

    /** 关联付款期次编号。 */
    private java.util.List<String> paymentPhaseNos = new java.util.ArrayList<>();

    /** 优先级，数值越小越高。 */
    private Integer priority;

    /** 未决条件/待核项标识。 */
    private java.util.List<String> openConditions = new java.util.ArrayList<>();

    /** EMPTY | GENERATING | READY | FAILED */
    private String descriptionStatus;

    private String descriptionMessage;

    private String activeRunId;
}
