package com.moonligh.caseanalysis.domain.caseanalysis.model;

import java.util.ArrayList;
import java.util.List;
import lombok.Data;

/**
 * 一个争点的可持久化检索计划。计划只描述检索意图，不是法律结论，也不包含可直接援引的条文。
 */
@Data
public class LegalRetrievalPlan {
    private String planId;
    private String issueId;
    private String issueTitle;
    private String retrievalRunId;
    private String issueType;
    private String legalQuestion;
    private String statuteQuery;
    private String caseQuery;
    /** RULE_TEMPLATE / MODEL_ASSISTED / RULE_RECOVERY。当前默认规则模板。 */
    private String mode;
    private boolean needsExactArticle;
    private List<String> preferredSources = new ArrayList<>();
    private List<String> requiredLegalElements = new ArrayList<>();
    /** 只保存已确认事实或证据的稳定 ID，不能把附件全文写入计划。 */
    private List<String> factRefs = new ArrayList<>();
    private String validationStatus;
}
