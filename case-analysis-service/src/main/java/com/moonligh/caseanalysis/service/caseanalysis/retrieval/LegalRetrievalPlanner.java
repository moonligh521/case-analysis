package com.moonligh.caseanalysis.service.caseanalysis.retrieval;

import com.moonligh.caseanalysis.domain.caseanalysis.model.CaseDisputeItem;
import com.moonligh.caseanalysis.domain.caseanalysis.model.LegalRetrievalPlan;
import com.moonligh.caseanalysis.infra.caseanalysis.CaseAnalysisSessionDocument;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

/**
 * P04 检索前的唯一计划入口：规则模板优先，按需调用受限模型，调用 MCP 前冻结 planId。
 */
@Component
@RequiredArgsConstructor
public class LegalRetrievalPlanner {

    private final LegalIssueClassifier classifier;
    private final RuleBasedQueryPlanFactory ruleFactory;
    private final ModelAssistedQueryPlanFactory modelFactory;
    private final RetrievalPlanPolicy policy;

    public LegalRetrievalPlan plan(CaseAnalysisSessionDocument doc, CaseDisputeItem dispute) {
        return plan(doc, dispute, doc == null ? null : doc.getRetrievalRunId(), 0);
    }

    public LegalRetrievalPlan plan(
            CaseAnalysisSessionDocument doc, CaseDisputeItem dispute, String retrievalRunId, int sequence) {
        LegalIssueClassifier.Classification classification = classifier.classify(dispute);
        LegalRetrievalPlan plan = ruleFactory.create(doc, dispute, classification);
        applyIssueIdentity(plan, dispute, retrievalRunId, sequence);
        if (policy.shouldUseModel(doc, dispute, classification, plan)) {
            LegalRetrievalPlan assisted = modelFactory.revise(doc, dispute, plan);
            if (assisted != null) {
                plan = assisted;
            }
            applyIssueIdentity(plan, dispute, retrievalRunId, sequence);
        }
        LegalRetrievalPlanValidator.capToBudget(plan);
        try {
            LegalRetrievalPlanValidator.validate(plan, plan.getFactRefs());
            if (!StringUtils.hasText(plan.getValidationStatus())) {
                plan.setValidationStatus("VALID");
            }
        } catch (IllegalArgumentException e) {
            plan.setFactRefs(List.of());
            LegalRetrievalPlanValidator.capToBudget(plan);
            plan.setMode("RULE_RECOVERY");
            plan.setValidationStatus("RULE_RECOVERY");
        }
        if (!StringUtils.hasText(plan.getMode())) {
            plan.setMode("RULE_TEMPLATE");
        }
        plan.setNeedsExactArticle(true);
        return plan;
    }

    public static void applyIssueIdentity(
            LegalRetrievalPlan plan, CaseDisputeItem dispute, String retrievalRunId, int sequence) {
        String issueId = dispute != null && StringUtils.hasText(dispute.getId())
                ? dispute.getId().trim()
                : "unidentified-issue";
        plan.setIssueId(issueId);
        plan.setIssueTitle(dispute == null || dispute.getTitle() == null ? "" : dispute.getTitle().trim());
        String run = StringUtils.hasText(retrievalRunId) ? retrievalRunId.trim() : "pending-run";
        plan.setRetrievalRunId(run);
        plan.setPlanId(run + ":plan:" + issueId + ":" + sequence);
    }
}
