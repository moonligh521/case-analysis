package com.moonligh.caseanalysis.domain.caseanalysis.model;

import java.util.ArrayList;
import java.util.List;
import lombok.Data;

/** 每个争点从 query 到可引用法条/类案的审计闭环。 */
@Data
public class RetrievalClosureRecord {
    private String planId;
    private String issueId;
    private String retrievalRunId;
    private int statuteCandidates;
    private int caseCandidates;
    private int verifiedArticles;
    private int auditableCases;
    /** EXACT_ARTICLE_RESOLVED / ARTICLE_UNRESOLVED / CASE_ONLY / EMPTY。 */
    private String statuteStatus;
    private String caseStatus;
    private List<String> unresolvedReasons = new ArrayList<>();
    /** 本争点命中的 retrievalHitId，供下游 sourceId 回链。 */
    private List<String> candidateHitIds = new ArrayList<>();

    /** CLOSED | NO_CITABLE_LAW | NO_ANALOGOUS_CASE | FAILED（P05 检索闭环）。 */
    private String closureStatus;

    /** 下游消费方，如 P06/P07/P08。 */
    private List<String> usedBy = new ArrayList<>();

    /**
     * 检索命中生命周期：RETRIEVED / VERIFIED / SNAPSHOT_FROZEN / CONSUMED / FINAL_VALIDATED /
     * NO_CITABLE_LAW / NO_ANALOGOUS_CASE。
     */
    private String lifecycleStatus;
}
