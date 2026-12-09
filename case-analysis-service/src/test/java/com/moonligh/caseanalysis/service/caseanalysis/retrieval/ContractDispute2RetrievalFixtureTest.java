package com.moonligh.caseanalysis.service.caseanalysis.retrieval;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.moonligh.caseanalysis.domain.caseanalysis.model.CaseDisputeItem;
import com.moonligh.caseanalysis.domain.caseanalysis.model.CaseOrganizeSnapshot;
import com.moonligh.caseanalysis.domain.caseanalysis.model.LegalRetrievalPlan;
import com.moonligh.caseanalysis.domain.caseanalysis.model.RetrievalClosureRecord;
import com.moonligh.caseanalysis.domain.caseanalysis.model.StatuteResolutionTask;
import com.moonligh.caseanalysis.infra.caseanalysis.CaseAnalysisSessionDocument;
import com.moonligh.caseanalysis.infra.pkulaw.PkuLawProperties;
import java.util.List;
import org.junit.jupiter.api.Test;

class ContractDispute2RetrievalFixtureTest {

    @Test
    void paymentAcceptanceAndWarrantyEachHaveIndependentFrozenPlans() {
        LegalRetrievalPlanner planner = new LegalRetrievalPlanner(
                new LegalIssueClassifier(),
                new RuleBasedQueryPlanFactory(new CaseQueryComposer(new PkuLawProperties())),
                new ModelAssistedQueryPlanFactory(null),
                new RetrievalPlanPolicy());
        CaseAnalysisSessionDocument doc = new CaseAnalysisSessionDocument();
        CaseOrganizeSnapshot organize = new CaseOrganizeSnapshot();
        organize.setCauseOfAction("买卖合同纠纷");
        doc.setOrganize(organize);
        String runId = "rr-31";
        LegalRetrievalPlan payment = planner.plan(doc, dispute("payment-condition", "第三人付款条件是否阻却货款请求"), runId, 0);
        LegalRetrievalPlan acceptance = planner.plan(doc, dispute("delivery-acceptance", "到货签收与验收是否构成付款条件"), runId, 1);
        LegalRetrievalPlan warranty = planner.plan(doc, dispute("warranty-retainage", "质保期起算与尾款支付条件"), runId, 2);
        assertEquals("rr-31:plan:payment-condition:0", payment.getPlanId());
        assertEquals("rr-31:plan:delivery-acceptance:1", acceptance.getPlanId());
        assertEquals("rr-31:plan:warranty-retainage:2", warranty.getPlanId());
        assertEquals("PAYMENT_CONDITION", payment.getIssueType());
        assertEquals("DELIVERY_ACCEPTANCE", acceptance.getIssueType());
        assertEquals("WARRANTY_RETAINAGE", warranty.getIssueType());
        assertTrue(payment.getStatuteQuery().contains("付款条件"));
        assertTrue(acceptance.getStatuteQuery().contains("验收"));
        assertTrue(warranty.getStatuteQuery().contains("质保"));
        doc.setRetrievalPlans(List.of(payment, acceptance, warranty));
        doc.getRetrievalClosures().add(closure(payment, "ARTICLE_UNRESOLVED", "NO_ARTICLE_NUMBER"));
        doc.getRetrievalClosures().add(closure(acceptance, "EXACT_ARTICLE_RESOLVED", null));
        doc.getRetrievalClosures().add(closure(warranty, "ARTICLE_UNRESOLVED", "EXACT_LOOKUP_EMPTY"));
        StatuteResolutionTask unresolved = new StatuteResolutionTask();
        unresolved.setPlanId(payment.getPlanId());
        unresolved.setState("ARTICLE_NUMBER_MISSING");
        unresolved.setLastErrorCode("NO_ARTICLE_NUMBER");
        unresolved.setAttempt(1);
        doc.getStatuteResolutionTasks().add(unresolved);
        assertEquals(3, RetrievalTraceAssembler.assemble(doc).size());
        assertNotNull(doc.getStatuteResolutionTasks().get(0).getLastErrorCode());
    }

    private static CaseDisputeItem dispute(String id, String title) {
        CaseDisputeItem item = new CaseDisputeItem();
        item.setId(id);
        item.setTitle(title);
        item.setRetrievalQuery(title);
        return item;
    }

    private static RetrievalClosureRecord closure(LegalRetrievalPlan plan, String status, String reason) {
        RetrievalClosureRecord c = new RetrievalClosureRecord();
        c.setPlanId(plan.getPlanId());
        c.setIssueId(plan.getIssueId());
        c.setStatuteStatus(status);
        if (reason != null) {
            c.getUnresolvedReasons().add(reason);
        }
        return c;
    }
}
