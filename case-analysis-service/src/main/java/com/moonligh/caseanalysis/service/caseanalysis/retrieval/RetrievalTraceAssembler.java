package com.moonligh.caseanalysis.service.caseanalysis.retrieval;

import com.moonligh.caseanalysis.domain.caseanalysis.model.CaseAnalysisResults;
import com.moonligh.caseanalysis.domain.caseanalysis.model.LegalRetrievalPlan;
import com.moonligh.caseanalysis.domain.caseanalysis.model.McpInvocationRecord;
import com.moonligh.caseanalysis.domain.caseanalysis.model.RetrievalClosureRecord;
import com.moonligh.caseanalysis.domain.caseanalysis.res.RetrievalTraceRes;
import com.moonligh.caseanalysis.infra.caseanalysis.CaseAnalysisSessionDocument;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import org.springframework.util.StringUtils;

/** 将会话内分散的计划、闭环、任务、恢复记录与下游 sourceId 投影为逐争点追踪。 */
public final class RetrievalTraceAssembler {
    private RetrievalTraceAssembler() {}

    public static List<RetrievalTraceRes> assemble(CaseAnalysisSessionDocument doc) {
        List<RetrievalTraceRes> out = new ArrayList<>();
        if (doc == null || doc.getRetrievalPlans() == null) return out;
        Set<String> judgmentIds = sourceIds(doc.getResults() == null ? null : doc.getResults().getJudgment());
        Set<String> lawIds = sourceIds(doc.getResults() == null ? null : doc.getResults().getLawApply());
        Set<String> opinionIds = sourceIds(doc.getResults() == null ? null : doc.getResults().getOpinion());
        Set<String> evidenceIds = sourceIds(doc.getResults() == null ? null : doc.getResults().getEvidence());
        Set<String> extendIds = sourceIds(doc.getResults() == null ? null : doc.getResults().getExtend());
        for (LegalRetrievalPlan plan : doc.getRetrievalPlans()) {
            if (plan == null) continue;
            RetrievalTraceRes row = new RetrievalTraceRes();
            row.setIssueId(plan.getIssueId()); row.setIssueTitle(plan.getIssueTitle());
            row.setStatuteQuery(plan.getStatuteQuery()); row.setCaseQuery(plan.getCaseQuery());
            Set<String> planHitIds = new LinkedHashSet<>();
            for (RetrievalClosureRecord c : doc.getRetrievalClosures() == null ? List.<RetrievalClosureRecord>of() : doc.getRetrievalClosures()) {
                if (c != null && plan.getPlanId() != null && plan.getPlanId().equals(c.getPlanId())) {
                    row.setStatuteCandidates(c.getStatuteCandidates()); row.setVerifiedArticles(c.getVerifiedArticles());
                    row.setCaseCandidates(c.getCaseCandidates()); row.setAuditableCases(c.getAuditableCases());
                    row.setStatuteStatus(c.getStatuteStatus()); row.setCaseStatus(c.getCaseStatus());
                    row.setUnresolvedReasons(c.getUnresolvedReasons() == null ? new ArrayList<>() : new ArrayList<>(c.getUnresolvedReasons()));
                    if (c.getCandidateHitIds() != null) planHitIds.addAll(c.getCandidateHitIds());
                }
            }
            int calls = 0;
            for (McpInvocationRecord record : doc.getMcpInvocationRecords() == null ? List.<McpInvocationRecord>of() : doc.getMcpInvocationRecords()) {
                if (record != null && plan.getPlanId() != null && plan.getPlanId().equals(record.getPlanId())) {
                    calls += record.getMcpCalls() == null ? 1 : record.getMcpCalls();
                }
            }
            row.setMcpCalls(calls);
            if (doc.getStatuteResolutionTasks() != null) doc.getStatuteResolutionTasks().stream()
                    .filter(t -> t != null && plan.getPlanId() != null && plan.getPlanId().equals(t.getPlanId()))
                    .forEach(t -> row.getResolutionTaskStates().add(t.getState() + (t.getLastErrorCode() == null ? "" : ":" + t.getLastErrorCode())));
            if (doc.getRecoveryRecords() != null) doc.getRecoveryRecords().stream()
                    .filter(r -> r != null && plan.getRetrievalRunId() != null && plan.getRetrievalRunId().equals(r.getRetrievalRunId()))
                    .forEach(r -> row.getRecoveryStatuses().add(r.getNode() + ":" + r.getFinalStatus()));
            if (intersects(planHitIds, judgmentIds)) row.getUsedByTabs().add("judgment");
            if (intersects(planHitIds, lawIds)) row.getUsedByTabs().add("lawApply");
            if (intersects(planHitIds, opinionIds)) row.getUsedByTabs().add("opinion");
            if (intersects(planHitIds, evidenceIds)) row.getUsedByTabs().add("evidence");
            if (intersects(planHitIds, extendIds)) row.getUsedByTabs().add("extend");
            out.add(row);
        }
        return out;
    }

    private static Set<String> sourceIds(Object block) {
        Set<String> ids = new LinkedHashSet<>();
        if (block instanceof CaseAnalysisResults.JudgmentBlock b && b.getSourceIds() != null) ids.addAll(b.getSourceIds());
        if (block instanceof CaseAnalysisResults.LawApplyBlock b && b.getSourceIds() != null) ids.addAll(b.getSourceIds());
        if (block instanceof CaseAnalysisResults.OpinionBlock b && b.getSourceIds() != null) ids.addAll(b.getSourceIds());
        if (block instanceof CaseAnalysisResults.EvidenceBlock b && b.getSourceIds() != null) ids.addAll(b.getSourceIds());
        if (block instanceof CaseAnalysisResults.ExtendBlock b && b.getSourceIds() != null) ids.addAll(b.getSourceIds());
        return ids;
    }

    private static boolean intersects(Set<String> left, Set<String> right) {
        if (left == null || left.isEmpty() || right == null || right.isEmpty()) return false;
        for (String id : left) {
            if (StringUtils.hasText(id) && right.contains(id)) return true;
        }
        return false;
    }
}
