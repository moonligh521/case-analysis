package com.moonligh.caseanalysis.service.caseanalysis.retrieval;

import static org.junit.jupiter.api.Assertions.assertEquals;

import com.moonligh.caseanalysis.domain.caseanalysis.model.LegalRetrievalPlan;
import com.moonligh.caseanalysis.domain.caseanalysis.model.RetrievalClosureRecord;
import com.moonligh.caseanalysis.infra.caseanalysis.CaseAnalysisSessionDocument;
import java.util.Map;
import org.junit.jupiter.api.Test;

class RetrievalClosureMetricsTest {

    @Test
    void computesClosureRateFromPlansAndClosures() {
        CaseAnalysisSessionDocument doc = new CaseAnalysisSessionDocument();
        LegalRetrievalPlan a = new LegalRetrievalPlan();
        a.setPlanId("p1");
        a.setMode("RULE_TEMPLATE");
        a.setStatuteQuery("买卖合同 付款条件");
        LegalRetrievalPlan b = new LegalRetrievalPlan();
        b.setPlanId("p2");
        b.setMode("RULE_RECOVERY");
        b.setStatuteQuery("买卖合同 验收");
        doc.getRetrievalPlans().add(a);
        doc.getRetrievalPlans().add(b);
        RetrievalClosureRecord c1 = new RetrievalClosureRecord();
        c1.setPlanId("p1");
        c1.setStatuteStatus("EXACT_ARTICLE_RESOLVED");
        RetrievalClosureRecord c2 = new RetrievalClosureRecord();
        c2.setPlanId("p2");
        c2.setStatuteStatus("ARTICLE_UNRESOLVED");
        c2.getUnresolvedReasons().add("NO_ARTICLE_NUMBER");
        doc.getRetrievalClosures().add(c1);
        doc.getRetrievalClosures().add(c2);
        Map<String, Object> metrics = RetrievalClosureMetrics.summarize(doc);
        assertEquals(0.5, (Double) metrics.get("verifiedArticleClosureRate"));
        assertEquals(1, metrics.get("articleUnresolvedCount"));
    }
}
