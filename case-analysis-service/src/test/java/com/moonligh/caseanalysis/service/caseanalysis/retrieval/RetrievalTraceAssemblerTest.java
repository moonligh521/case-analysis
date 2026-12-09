package com.moonligh.caseanalysis.service.caseanalysis.retrieval;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.moonligh.caseanalysis.domain.caseanalysis.model.CaseAnalysisResults;
import com.moonligh.caseanalysis.domain.caseanalysis.model.LegalRetrievalPlan;
import com.moonligh.caseanalysis.domain.caseanalysis.model.RetrievalClosureRecord;
import com.moonligh.caseanalysis.domain.caseanalysis.res.RetrievalTraceRes;
import com.moonligh.caseanalysis.infra.caseanalysis.CaseAnalysisSessionDocument;
import java.util.List;
import org.junit.jupiter.api.Test;

class RetrievalTraceAssemblerTest {

    @Test
    void linksDownstreamSourceIdsToUsedByTabs() {
        CaseAnalysisSessionDocument doc = new CaseAnalysisSessionDocument();
        LegalRetrievalPlan plan = new LegalRetrievalPlan();
        plan.setPlanId("rr-31:plan:payment-condition:0");
        plan.setIssueId("payment-condition");
        plan.setIssueTitle("第三人付款");
        plan.setRetrievalRunId("rr-31");
        plan.setStatuteQuery("买卖合同 第三人付款 付款条件 价款请求权");
        doc.getRetrievalPlans().add(plan);
        RetrievalClosureRecord closure = new RetrievalClosureRecord();
        closure.setPlanId(plan.getPlanId());
        closure.setStatuteStatus("EXACT_ARTICLE_RESOLVED");
        closure.setCandidateHitIds(List.of("rr-31:law-0"));
        closure.setVerifiedArticles(1);
        doc.getRetrievalClosures().add(closure);
        CaseAnalysisResults results = new CaseAnalysisResults();
        results.getLawApply().setSourceIds(List.of("rr-31:law-0"));
        results.getOpinion().setSourceIds(List.of("rr-31:law-0"));
        doc.setResults(results);
        List<RetrievalTraceRes> rows = RetrievalTraceAssembler.assemble(doc);
        assertEquals(1, rows.size());
        assertTrue(rows.get(0).getUsedByTabs().contains("lawApply"));
        assertTrue(rows.get(0).getUsedByTabs().contains("opinion"));
        assertEquals("EXACT_ARTICLE_RESOLVED", rows.get(0).getStatuteStatus());
    }
}
