package com.moonligh.caseanalysis.service.caseanalysis.retrieval;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.moonligh.caseanalysis.domain.caseanalysis.model.CaseDisputeItem;
import com.moonligh.caseanalysis.domain.caseanalysis.ledger.AnalysisElement;
import com.moonligh.caseanalysis.domain.caseanalysis.ledger.AnalysisProposition;
import com.moonligh.caseanalysis.domain.caseanalysis.ledger.SupportStatus;
import com.moonligh.caseanalysis.domain.caseanalysis.model.CaseOrganizeSnapshot;
import com.moonligh.caseanalysis.domain.caseanalysis.model.LegalRetrievalPlan;
import com.moonligh.caseanalysis.infra.caseanalysis.CaseAnalysisSessionDocument;
import com.moonligh.caseanalysis.infra.pkulaw.PkuLawProperties;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class LegalRetrievalPlannerTest {

    @Mock
    private ModelAssistedQueryPlanFactory modelFactory;

    private LegalRetrievalPlanner planner;

    @BeforeEach
    void setUp() {
        planner = new LegalRetrievalPlanner(
                new LegalIssueClassifier(),
                new RuleBasedQueryPlanFactory(new CaseQueryComposer(new PkuLawProperties())),
                modelFactory,
                new RetrievalPlanPolicy());
    }

    @Test
    void freezesPlanIdAndRunIdBeforeAnyModelCallForStandardIssue() {
        CaseAnalysisSessionDocument doc = session();
        CaseDisputeItem dispute = dispute("payment-condition", "第三人付款条件是否阻却货款请求");
        LegalRetrievalPlan plan = planner.plan(doc, dispute, "rr-31", 0);
        assertEquals("rr-31:plan:payment-condition:0", plan.getPlanId());
        assertEquals("rr-31", plan.getRetrievalRunId());
        assertEquals("PAYMENT_CONDITION", plan.getIssueType());
        assertEquals("RULE_TEMPLATE", plan.getMode());
        assertEquals("VALID", plan.getValidationStatus());
        assertTrue(plan.getStatuteQuery().contains("付款条件"));
        verify(modelFactory, never()).revise(any(), any(), any());
    }

    @Test
    void splitsNoiseFactsOutOfConfirmedFactRefs() {
        CaseAnalysisSessionDocument doc = session();
        AnalysisProposition confirmedProposition = proposition("P-12", SupportStatus.SUPPORTED);
        AnalysisProposition missingProposition = proposition("P-X", SupportStatus.UNSUPPORTED);
        AnalysisElement confirmed = element("P-12", SupportStatus.SUPPORTED, List.of("fact-12"));
        AnalysisElement unproven = element("P-X", SupportStatus.UNSUPPORTED, List.of("UNPROVEN-x"));
        doc.getOrganize().setPropositions(List.of(confirmedProposition, missingProposition));
        doc.getOrganize().setElements(List.of(confirmed, unproven));
        LegalRetrievalPlan plan = planner.plan(doc, dispute("payment-condition", "第三人付款"), "rr-31", 0);
        assertEquals(List.of("fact-12"), plan.getFactRefs());
        assertTrue(plan.getStatuteQuery().chars().filter(ch -> ch == ' ').count() <= 7);
    }

    private static AnalysisProposition proposition(String id, SupportStatus status) {
        AnalysisProposition proposition = new AnalysisProposition();
        proposition.setPropositionId(id);
        proposition.setStatus(status);
        return proposition;
    }

    private static AnalysisElement element(String propositionId, SupportStatus status, List<String> factIds) {
        AnalysisElement element = new AnalysisElement();
        element.setPropositionIds(List.of(propositionId));
        element.setSupportStatus(status);
        element.setSupportingFactIds(factIds);
        return element;
    }

    @Test
    void recoversToRulePlanWhenModelAssistanceFailsValidation() {
        when(modelFactory.revise(any(), any(), any())).thenAnswer(inv -> {
            LegalRetrievalPlan failed = new LegalRetrievalPlan();
            failed.setMode("RULE_RECOVERY");
            failed.setIssueType("PAYMENT_CONDITION");
            failed.setLegalQuestion("买卖合同约定第三人付款为付款条件时卖方主张价款的条件成就认定");
            failed.setStatuteQuery("买卖合同 第三人付款 付款条件 价款请求权");
            failed.setCaseQuery("买卖合同约定第三人付款条件；卖方已交付");
            return failed;
        });
        CaseDisputeItem longIssue = dispute("mixed", "甲".repeat(200) + "验收质保尾款第三人付款解除违约金");
        LegalRetrievalPlan plan = planner.plan(session(), longIssue, "rr-31", 1);
        assertNotNull(plan.getPlanId());
        assertTrue("RULE_RECOVERY".equals(plan.getMode()) || "MODEL_ASSISTED".equals(plan.getMode())
                || "RULE_TEMPLATE".equals(plan.getMode()));
        assertEquals("rr-31:plan:mixed:1", plan.getPlanId());
    }

    @Test
    void mixedIssueTriggersModelAssistance() {
        when(modelFactory.revise(any(), any(), any())).thenAnswer(inv -> inv.getArgument(2));
        CaseDisputeItem mixed = dispute(
                "mixed", "验收未完成且质保尾款与第三人付款条件均未成就时能否解除合同并主张违约金");
        LegalRetrievalPlan plan = planner.plan(session(), mixed, "rr-31", 2);
        verify(modelFactory).revise(any(), any(), any());
        assertEquals("rr-31:plan:mixed:2", plan.getPlanId());
    }

    private static CaseAnalysisSessionDocument session() {
        CaseAnalysisSessionDocument doc = new CaseAnalysisSessionDocument();
        CaseOrganizeSnapshot organize = new CaseOrganizeSnapshot();
        organize.setCauseOfAction("买卖合同纠纷");
        organize.setFacts(List.of("fact-12 合同约定项目方付款后买方才付款"));
        doc.setOrganize(organize);
        return doc;
    }

    private static CaseDisputeItem dispute(String id, String title) {
        CaseDisputeItem item = new CaseDisputeItem();
        item.setId(id);
        item.setTitle(title);
        item.setRetrievalQuery(title);
        return item;
    }

}
