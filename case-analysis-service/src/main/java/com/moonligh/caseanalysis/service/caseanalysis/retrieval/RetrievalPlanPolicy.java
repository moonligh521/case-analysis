package com.moonligh.caseanalysis.service.caseanalysis.retrieval;

import com.moonligh.caseanalysis.domain.caseanalysis.model.CaseDisputeItem;
import com.moonligh.caseanalysis.domain.caseanalysis.model.LegalRetrievalPlan;
import com.moonligh.caseanalysis.infra.caseanalysis.CaseAnalysisSessionDocument;
import org.springframework.stereotype.Component;

/**
 * 规则优先：仅当争点过长、分类低置信、混合类型或同类闭环率过低时才调用受限模型。
 */
@Component
public class RetrievalPlanPolicy {

    public static final double SCORE_THRESHOLD = 0.45;
    public static final int LONG_ISSUE_CHARS = 180;
    public static final double CLOSURE_RATE_THRESHOLD = 0.5;

    public boolean shouldUseModel(
            CaseAnalysisSessionDocument doc,
            CaseDisputeItem dispute,
            LegalIssueClassifier.Classification classification,
            LegalRetrievalPlan rulePlan) {
        if (classification != null && classification.mixed()) {
            return true;
        }
        if (classification != null && classification.score() < SCORE_THRESHOLD) {
            return true;
        }
        if (issueLength(dispute) > LONG_ISSUE_CHARS) {
            return true;
        }
        if (rulePlan != null && "ARTICLE_MISSING_ROUND".equals(rulePlan.getValidationStatus())) {
            return true;
        }
        return recentClosureRate(doc, classification == null ? null : classification.primaryType()) < CLOSURE_RATE_THRESHOLD
                && hasRecentSameType(doc, classification == null ? null : classification.primaryType());
    }

    static int issueLength(CaseDisputeItem dispute) {
        return LegalIssueClassifier.textOf(dispute).length();
    }

    private static boolean hasRecentSameType(CaseAnalysisSessionDocument doc, String issueType) {
        if (doc == null || doc.getRetrievalPlans() == null || issueType == null) {
            return false;
        }
        return doc.getRetrievalPlans().stream()
                .filter(p -> p != null && issueType.equals(p.getIssueType()))
                .limit(3)
                .count() > 0;
    }

    private static double recentClosureRate(CaseAnalysisSessionDocument doc, String issueType) {
        if (doc == null || doc.getRetrievalPlans() == null || doc.getRetrievalClosures() == null || issueType == null) {
            return 1.0;
        }
        var recent = doc.getRetrievalPlans().stream()
                .filter(p -> p != null && issueType.equals(p.getIssueType()))
                .limit(3)
                .toList();
        if (recent.isEmpty()) {
            return 1.0;
        }
        int closed = 0;
        for (var plan : recent) {
            boolean resolved = doc.getRetrievalClosures().stream()
                    .anyMatch(c -> c != null && plan.getPlanId() != null && plan.getPlanId().equals(c.getPlanId())
                            && ("CITABLE_FOR_P07".equals(c.getStatuteStatus())
                            || "SNAPSHOT_FROZEN".equals(c.getStatuteStatus())
                            || "EXACT_ARTICLE_RESOLVED".equals(c.getStatuteStatus())));
            if (resolved) {
                closed++;
            }
        }
        return closed * 1.0 / recent.size();
    }
}
