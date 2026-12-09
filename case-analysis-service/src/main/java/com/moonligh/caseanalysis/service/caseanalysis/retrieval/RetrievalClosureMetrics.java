package com.moonligh.caseanalysis.service.caseanalysis.retrieval;

import com.moonligh.caseanalysis.domain.caseanalysis.model.LegalRetrievalPlan;
import com.moonligh.caseanalysis.domain.caseanalysis.model.McpInvocationRecord;
import com.moonligh.caseanalysis.domain.caseanalysis.model.RecoveryRecord;
import com.moonligh.caseanalysis.domain.caseanalysis.model.RetrievalClosureRecord;
import com.moonligh.caseanalysis.domain.caseanalysis.model.StatuteResolutionTask;
import com.moonligh.caseanalysis.infra.caseanalysis.CaseAnalysisSessionDocument;
import java.util.LinkedHashMap;
import java.util.Map;
import org.springframework.util.StringUtils;

/** 第 31 轮及之后每轮输出的检索闭环指标。 */
public final class RetrievalClosureMetrics {

    private RetrievalClosureMetrics() {}

    public static Map<String, Object> summarize(CaseAnalysisSessionDocument doc) {
        Map<String, Object> out = new LinkedHashMap<>();
        int plans = size(doc == null ? null : doc.getRetrievalPlans());
        int resolved = 0;
        int unresolved = 0;
        Map<String, Integer> unresolvedByCode = new LinkedHashMap<>();
        if (doc != null && doc.getRetrievalClosures() != null) {
            for (RetrievalClosureRecord c : doc.getRetrievalClosures()) {
                if (c == null) continue;
                if ("CITABLE_FOR_P07".equals(c.getStatuteStatus())
                        || "SNAPSHOT_FROZEN".equals(c.getStatuteStatus())
                        || "EXACT_ARTICLE_RESOLVED".equals(c.getStatuteStatus())) resolved++;
                else if ("ARTICLE_UNRESOLVED".equals(c.getStatuteStatus())) {
                    unresolved++;
                    if (c.getUnresolvedReasons() != null) {
                        for (String reason : c.getUnresolvedReasons()) {
                            String code = reason == null ? "UNKNOWN" : reason.split("[:：]", 2)[0];
                            unresolvedByCode.merge(code, 1, Integer::sum);
                        }
                    }
                }
            }
        }
        int exactTriggered = 0;
        int exactResolved = 0;
        int exactRetryResolved = 0;
        if (doc != null && doc.getStatuteResolutionTasks() != null) {
            for (StatuteResolutionTask t : doc.getStatuteResolutionTasks()) {
                if (t == null) continue;
                exactTriggered++;
                if ("CITABLE_FOR_P07".equals(t.getState())
                        || "SNAPSHOT_FROZEN".equals(t.getState())
                        || "EXACT_ARTICLE_RESOLVED".equals(t.getState())) {
                    exactResolved++;
                    if (t.getAttempt() != null && t.getAttempt() > 1) exactRetryResolved++;
                }
            }
        }
        int queryChars = 0;
        int overBudget = 0;
        int modelPlans = 0;
        int ruleRecovery = 0;
        if (doc != null && doc.getRetrievalPlans() != null) {
            for (LegalRetrievalPlan p : doc.getRetrievalPlans()) {
                if (p == null) continue;
                int n = p.getStatuteQuery() == null ? 0 : p.getStatuteQuery().length();
                queryChars += n;
                if (n > 240) overBudget++;
                if ("MODEL_ASSISTED".equals(p.getMode())) modelPlans++;
                if ("RULE_RECOVERY".equals(p.getMode())) ruleRecovery++;
            }
        }
        int fallback = 0;
        int unexplainedFallback = 0;
        if (doc != null && doc.getRecoveryRecords() != null) {
            for (RecoveryRecord r : doc.getRecoveryRecords()) {
                if (r == null) continue;
                if (!RecoveryRecorder.MODEL_OK.equals(r.getFinalStatus())) fallback++;
                if (!StringUtils.hasText(r.getOriginalStatus()) || !StringUtils.hasText(r.getFinalStatus())) {
                    unexplainedFallback++;
                }
            }
        }
        int mcpCalls = 0;
        long mcpElapsed = 0;
        int mcpFailed = 0;
        if (doc != null && doc.getMcpInvocationRecords() != null) {
            for (McpInvocationRecord r : doc.getMcpInvocationRecords()) {
                if (r == null) continue;
                mcpCalls += r.getMcpCalls() == null ? 1 : r.getMcpCalls();
                mcpElapsed += r.getElapsedMs() == null ? 0 : r.getElapsedMs();
                if ("FAILED".equals(r.getTransportStatus()) || "FAILED".equals(r.getStatus())) mcpFailed++;
            }
        }
        int sourceLinked = 0;
        int sourceTabs = 0;
        if (doc != null && doc.getResults() != null) {
            sourceTabs = 5;
            var traces = RetrievalTraceAssembler.assemble(doc);
            for (var trace : traces) {
                if (trace != null && trace.getUsedByTabs() != null) {
                    sourceLinked += trace.getUsedByTabs().size();
                }
            }
        }
        out.put("coreIssueCount", plans);
        out.put("verifiedArticleClosureRate", plans == 0 ? 0.0 : resolved * 1.0 / plans);
        out.put("articleUnresolvedCount", unresolved);
        out.put("articleUnresolvedByCode", unresolvedByCode);
        out.put("exactLookupTriggerRate", plans == 0 ? 0.0 : exactTriggered * 1.0 / plans);
        out.put("exactLookupSuccessRate", exactTriggered == 0 ? 0.0 : exactResolved * 1.0 / exactTriggered);
        out.put("exactLookupRetrySuccessRate", exactTriggered == 0 ? 0.0 : exactRetryResolved * 1.0 / exactTriggered);
        out.put("avgStatuteQueryChars", plans == 0 ? 0.0 : queryChars * 1.0 / plans);
        out.put("queryOverBudgetRate", plans == 0 ? 0.0 : overBudget * 1.0 / plans);
        out.put("modelPlanRate", plans == 0 ? 0.0 : modelPlans * 1.0 / plans);
        out.put("ruleRecoveryRate", plans == 0 ? 0.0 : ruleRecovery * 1.0 / plans);
        out.put("fallbackCount", fallback);
        out.put("unexplainedFallbackCount", unexplainedFallback);
        out.put("sourceIdBacktraceRate", sourceTabs == 0 ? 0.0 : Math.min(1.0, sourceLinked * 1.0 / sourceTabs));
        out.put("mcpCalls", mcpCalls);
        out.put("mcpElapsedMs", mcpElapsed);
        out.put("mcpFailureRate", mcpCalls == 0 ? 0.0 : mcpFailed * 1.0 / mcpCalls);
        return out;
    }

    private static int size(java.util.Collection<?> c) {
        return c == null ? 0 : c.size();
    }
}
