package com.moonligh.caseanalysis.domain.document.res;

import lombok.Data;

import java.util.List;

/**
 * 面板条目：type=2 用法条字段，type=3 用案例字段（同一结构便于前端）。
 */
@Data
public class DocumentPanelItem {

    // --- type=2 法律依据 ---

    /** 法规名称 */
    private String name;
    /** 条号，如「第675条」 */
    private String articleNo;
    /** 法条原文 */
    private String content;
    /** 对本案适用解释（二次 LLM） */
    private String explanation;
    /** 效力位阶，如法律/行政法规 */
    private String effectiveness;
    /** 时效状态，如现行有效 */
    private String timeliness;
    /** 因案情存在历史行为时间而补检出的候选，不能直接视为该行为时有效版本。 */
    private Boolean historicalCandidate;
    /** 施行日期，精确取条校验用。 */
    private String implementDate;

    // --- type=3 参考案例 ---

    /** 案例标题 */
    private String title;
    /** 案号 */
    private String caseNo;
    /** 裁判要旨/摘要 */
    private String summary;
    /** 与本案相关性（二次 LLM） */
    private String relevance;

    /** 承办法院 */
    private String court;
    /** 裁判日期 */
    private String decisionDate;
    /** 文书下发/公布日期 */
    private String issueDate;
    /** 文书类型展示，如「判决」 */
    private String docType;
    /** 法院认为 */
    private String courtOpinion;
    /** 裁判结果 */
    private String judgmentResult;
    /** 法宝链接 */
    private String url;

    /** 案由（落库/展示） */
    private String causeName;
    /** 案件类型，如民事一审、首次执行 */
    private String caseType;
    /** 审理程序，如简易程序、执行 */
    private String procedureName;
    /** 审判人员（带角色，落子表） */
    private List<CaseStaff> staff;
    /** 引用法条（每行一条，落子表） */
    private List<String> citedLawItems;
    /** 当事人（按角色分行，落子表） */
    private List<CaseParty> parties;
    /** 审理经过 */
    private String trialProcess;
    /** 原告诉请 */
    private String plaintiffClaims;
    /** 被告答辩 */
    private String defenseViewpoint;
    /** 查明事实 / 案件概述 */
    private String caseOverview;

    // --- 可选检索元数据 ---

    /** legal_rag_chunk id */
    private Long chunkId;
    /** 本次 retrievalRunId 内稳定命中 id，如 hit-case-0 / hit-law-1 */
    private String retrievalHitId;
    /** 相似度分 */
    private Double score;
    /** 是否为主题/案由规范算出的必选条（适用筛选默认保留） */
    private Boolean mandatory;

    /**
     * 法条条目。
     */
    public static DocumentPanelItem statute(String name,
                                            String articleNo,
                                            String content,
                                            String explanation) {
        DocumentPanelItem item = new DocumentPanelItem();
        item.setName(name);
        item.setArticleNo(articleNo);
        item.setContent(content);
        item.setExplanation(explanation);
        return item;
    }

    /**
     * 案例条目。
     */
    public static DocumentPanelItem referenceCase(String title,
                                                  String caseNo,
                                                  String summary,
                                                  String relevance) {
        DocumentPanelItem item = new DocumentPanelItem();
        item.setTitle(title);
        item.setCaseNo(caseNo);
        item.setSummary(summary);
        item.setRelevance(relevance);
        return item;
    }
}
