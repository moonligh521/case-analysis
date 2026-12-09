package com.moonligh.caseanalysis.domain.caseanalysis.model;

import com.moonligh.caseanalysis.analysis.FactSourceCoverageGate;
import com.moonligh.caseanalysis.analysis.FactSummaryRevision;
import com.moonligh.caseanalysis.infra.caseanalysis.CaseAnalysisSessionDocument;
import com.moonligh.caseanalysis.material.OcrRevision;
import java.util.ArrayList;
import java.util.List;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * 节点质量评估上下文。字段按节点选用；未接线阶段允许为空并由 evaluator 给结构分。
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class NodeQualityContext {

    private String sessionId;
    private String nodeCode;
    /** 对应 {@code CaseAnalysisNodeRunSupport} 的 step runId。 */
    private String stepRunId;
    /** 分析全局 runId（预算/质量报告聚合键）。 */
    private String runId;
    private CaseAnalysisSessionDocument doc;
    private String inputRevision;
    private String outputDigest;
    /** P03 Fallback / DEGRADED_EVIDENCE_GAP 等降级路径。 */
    private boolean degraded;

    @Builder.Default
    private List<NodeQualityReport> upstreamReports = new ArrayList<>();

    // --- P03 ---
    @Builder.Default
    private List<String> plaintiffs = new ArrayList<>();
    @Builder.Default
    private List<String> defendants = new ArrayList<>();
    @Builder.Default
    private List<ContractPaymentPhase> paymentPhases = new ArrayList<>();
    @Builder.Default
    private List<PendingCheck> pendingChecks = new ArrayList<>();
    @Builder.Default
    private List<OrganizeFactHook> facts = new ArrayList<>();
    private boolean hasBreachFact;
    private boolean partyPollution;
    private boolean paymentConditionOverstated;
    /** factCompleteness 总体：COMPLETE / PARTIAL / MISSING */
    private String factCompleteness;
    private int partyDefectCount;
    @Builder.Default
    private List<String> missingFactKeys = new ArrayList<>();
    /** READY / READY_WITH_RISK 且可进下游时，发票/流水/终验缺口不得红线封顶 84。 */
    private boolean canRunDownstream;

    // --- P01 OCR ---
    @Builder.Default
    private List<OcrPageStat> ocrPages = new ArrayList<>();
    @Builder.Default
    private List<OcrKeyFieldStat> keyFields = new ArrayList<>();
    private Boolean tableFidelityOk;

    // --- P02 ---
    private FactSummaryRevision factSummary;
    @Builder.Default
    private List<OcrRevision> ocrRevisions = new ArrayList<>();
    private FactSourceCoverageGate.GateResult factSourceGateResult;
    private Boolean attachmentCoverageComplete;

    /** Thin P04–P10: explicit structural failure flag. */
    private boolean structuralIncomplete;

    // --- P04 issue mapping ---
    @Builder.Default
    private List<IssueCandidateHook> issueCandidates = new ArrayList<>();
    private boolean hasUnmappedIssueFact;

    // --- P05 retrieval closure ---
    @Builder.Default
    private List<String> retrievalClosureStatuses = new ArrayList<>();
    private boolean hasUnverifiedCitation;

    // --- P06–P10 实质成果质量 ---
    private int resultContentItems;
    private int resultSourceIds;
    private int resultIssueCoverage;
    private int resultActionItems;
    private boolean resultBoundaryPresent;
    private boolean resultLegitimateEmpty;

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class OrganizeFactHook {
        private String factType;
        private String text;
        @Builder.Default
        private List<String> sourceIds = new ArrayList<>();
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class IssueCandidateHook {
        private String issueCode;
        @Builder.Default
        private List<String> factIds = new ArrayList<>();
        private Integer priority;
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class OcrPageStat {
        private int pageNo;
        /** SUCCESS / FAILED / MANUAL_CONFIRMED / UNKNOWN */
        private String status;
        private double confidence;
        private boolean recoverable;
        private boolean tablePage;
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class OcrKeyFieldStat {
        private String fieldCode;
        private double confidence;
        /** 金额/日期/付款条款等关键页。 */
        private boolean keyPage;
    }
}
