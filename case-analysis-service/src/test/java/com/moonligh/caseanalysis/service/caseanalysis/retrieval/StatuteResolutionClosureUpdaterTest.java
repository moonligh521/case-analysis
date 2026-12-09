package com.moonligh.caseanalysis.service.caseanalysis.retrieval;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.moonligh.caseanalysis.domain.caseanalysis.model.RetrievalClosureRecord;
import com.moonligh.caseanalysis.domain.caseanalysis.model.StatuteResolutionTask;
import com.moonligh.caseanalysis.domain.document.res.DocumentPanelItem;
import com.moonligh.caseanalysis.infra.caseanalysis.CaseAnalysisSessionDocument;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

class StatuteResolutionClosureUpdaterTest {

    @Test
    void onlyMatchingPlanIsMarkedResolvedAfterExactLookup() {
        CaseAnalysisSessionDocument doc = new CaseAnalysisSessionDocument();
        doc.setRetrievalRunId("rr-31");
        RetrievalClosureRecord payment = closure("rr-31:plan:payment-condition:0", "ARTICLE_UNRESOLVED");
        RetrievalClosureRecord warranty = closure("rr-31:plan:warranty-retainage:2", "ARTICLE_UNRESOLVED");
        doc.setRetrievalClosures(new ArrayList<>(List.of(payment, warranty)));
        StatuteResolutionTask resolved = new StatuteResolutionTask();
        resolved.setPlanId(payment.getPlanId());
        resolved.setState("EXACT_ARTICLE_RESOLVED");
        resolved.setLawName("中华人民共和国民法典");
        resolved.setArticleNo("第626条");
        StatuteResolutionTask pending = new StatuteResolutionTask();
        pending.setPlanId(warranty.getPlanId());
        pending.setState("RETRY_PENDING");
        pending.setLastErrorCode("EXACT_LOOKUP_EMPTY");
        doc.setStatuteResolutionTasks(List.of(resolved, pending));
        DocumentPanelItem item = DocumentPanelItem.statute(
                "中华人民共和国民法典", "第626条",
                "买受人应当按照约定的数额和支付方式支付价款。买受人应当按照约定的数额和支付方式支付价款。",
                null);
        item.setRetrievalHitId("hit-law-rr-31-0");
        doc.setStatuteHits(new ArrayList<>(List.of(item)));
        StatuteResolutionClosureUpdater.refresh(doc);
        assertEquals("SNAPSHOT_FROZEN", payment.getStatuteStatus());
        assertTrue(payment.getCandidateHitIds().contains("hit-law-rr-31-0"));
        assertEquals("ARTICLE_UNRESOLVED", warranty.getStatuteStatus());
        assertEquals(1, payment.getVerifiedArticles());
        assertEquals(0, warranty.getVerifiedArticles());
        assertTrue(warranty.getUnresolvedReasons().stream().anyMatch(r -> r.startsWith("EXACT_LOOKUP_EMPTY")));
    }

    private static RetrievalClosureRecord closure(String planId, String status) {
        RetrievalClosureRecord c = new RetrievalClosureRecord();
        c.setPlanId(planId);
        c.setStatuteStatus(status);
        c.setVerifiedArticles(0);
        c.getUnresolvedReasons().add("NO_VERIFIED_ARTICLE: 候选法规未同时具备条号、原文与现行时效");
        return c;
    }
}
