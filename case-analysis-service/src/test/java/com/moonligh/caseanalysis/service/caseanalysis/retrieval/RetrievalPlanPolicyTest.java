package com.moonligh.caseanalysis.service.caseanalysis.retrieval;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.moonligh.caseanalysis.domain.caseanalysis.model.CaseDisputeItem;
import com.moonligh.caseanalysis.domain.caseanalysis.model.LegalRetrievalPlan;
import com.moonligh.caseanalysis.domain.caseanalysis.model.RetrievalClosureRecord;
import com.moonligh.caseanalysis.infra.caseanalysis.CaseAnalysisSessionDocument;
import java.util.List;
import org.junit.jupiter.api.Test;

class RetrievalPlanPolicyTest {

    private final RetrievalPlanPolicy policy = new RetrievalPlanPolicy();

    @Test
    void usesRuleTemplateForShortSingleTypeIssue() {
        CaseDisputeItem dispute = dispute("第三人付款条件是否阻却货款请求");
        LegalIssueClassifier.Classification c = new LegalIssueClassifier.Classification(
                "PAYMENT_CONDITION", List.of("PAYMENT_CONDITION"), 0.8, false);
        assertFalse(policy.shouldUseModel(new CaseAnalysisSessionDocument(), dispute, c, new LegalRetrievalPlan()));
    }

    @Test
    void usesModelWhenIssueLongerThan180Chars() {
        CaseDisputeItem dispute = dispute("甲".repeat(181));
        LegalIssueClassifier.Classification c = new LegalIssueClassifier.Classification(
                "PAYMENT_CONDITION", List.of("PAYMENT_CONDITION"), 0.9, false);
        assertTrue(policy.shouldUseModel(new CaseAnalysisSessionDocument(), dispute, c, new LegalRetrievalPlan()));
    }

    @Test
    void usesModelWhenClassificationScoreBelowThreshold() {
        CaseDisputeItem dispute = dispute("管辖权");
        LegalIssueClassifier.Classification c = new LegalIssueClassifier.Classification(
                "GENERAL_CONTRACT", List.of(), 0.2, false);
        assertTrue(policy.shouldUseModel(new CaseAnalysisSessionDocument(), dispute, c, new LegalRetrievalPlan()));
    }

    @Test
    void usesModelWhenMixedTypesDetected() {
        CaseDisputeItem dispute = dispute("验收与质保尾款");
        LegalIssueClassifier.Classification c = new LegalIssueClassifier.Classification(
                "DELIVERY_ACCEPTANCE",
                List.of("DELIVERY_ACCEPTANCE", "WARRANTY_RETAINAGE"),
                0.7,
                true);
        assertTrue(policy.shouldUseModel(new CaseAnalysisSessionDocument(), dispute, c, new LegalRetrievalPlan()));
    }

    @Test
    void usesModelWhenRecentSameTypeClosureRateIsLow() {
        CaseAnalysisSessionDocument doc = new CaseAnalysisSessionDocument();
        LegalRetrievalPlan recent = new LegalRetrievalPlan();
        recent.setIssueType("PAYMENT_CONDITION");
        recent.setPlanId("old-1");
        doc.getRetrievalPlans().add(recent);
        RetrievalClosureRecord closure = new RetrievalClosureRecord();
        closure.setPlanId("old-1");
        closure.setStatuteStatus("ARTICLE_UNRESOLVED");
        doc.getRetrievalClosures().add(closure);
        CaseDisputeItem dispute = dispute("第三人付款");
        LegalIssueClassifier.Classification c = new LegalIssueClassifier.Classification(
                "PAYMENT_CONDITION", List.of("PAYMENT_CONDITION"), 0.9, false);
        assertTrue(policy.shouldUseModel(doc, dispute, c, new LegalRetrievalPlan()));
    }

    private static CaseDisputeItem dispute(String title) {
        CaseDisputeItem item = new CaseDisputeItem();
        item.setTitle(title);
        item.setRetrievalQuery(title);
        return item;
    }
}
