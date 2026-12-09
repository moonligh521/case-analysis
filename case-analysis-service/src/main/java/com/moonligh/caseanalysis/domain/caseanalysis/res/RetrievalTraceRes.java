package com.moonligh.caseanalysis.domain.caseanalysis.res;

import java.util.ArrayList;
import java.util.List;
import lombok.Data;

/** 结果页逐争点检索闭环投影。 */
@Data
public class RetrievalTraceRes {
    private String issueId;
    private String issueTitle;
    private String statuteQuery;
    private String caseQuery;
    private Integer mcpCalls;
    private Integer statuteCandidates;
    private Integer verifiedArticles;
    private Integer caseCandidates;
    private Integer auditableCases;
    private String statuteStatus;
    private String caseStatus;
    private List<String> unresolvedReasons = new ArrayList<>();
    private List<String> resolutionTaskStates = new ArrayList<>();
    private List<String> recoveryStatuses = new ArrayList<>();
    private List<String> usedByTabs = new ArrayList<>();
}
