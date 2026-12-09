package com.moonligh.caseanalysis.service.caseanalysis.retrieval;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.moonligh.caseanalysis.domain.document.res.DocumentPanelItem;
import com.moonligh.caseanalysis.service.caseanalysis.dispute.IssueCandidate;
import java.util.List;
import org.junit.jupiter.api.Test;

class RetrievalClosureServiceTest {

    private final RetrievalClosureService service = new RetrievalClosureService();

    @Test
    void unhitSourcesCannotBeCitedAndYieldNoCitableLaw() {
        IssueCandidate issue = new IssueCandidate(
                "PAYMENT_DUE", List.of("F01"), List.of("1"), 20, List.of());

        DocumentPanelItem weak = new DocumentPanelItem();
        weak.setName("中华人民共和国民法典");
        weak.setArticleNo(""); // 缺条号 → 不可引用
        weak.setContent("内容不足以核验");
        weak.setRetrievalHitId("hit-unverified");

        DocumentPanelItem noContent = new DocumentPanelItem();
        noContent.setName("中华人民共和国民法典");
        noContent.setArticleNo("第577条");
        noContent.setContent("短");
        noContent.setRetrievalHitId("hit-short");

        RetrievalClosure closure = service.resolve(
                issue,
                RetrievalClosureService.RetrievalSnapshot.of(
                        "run-1", List.of(weak, noContent), List.of()));

        assertEquals(RetrievalClosureStatus.NO_CITABLE_LAW, closure.status());
        assertFalse(closure.allowsCitation());
        assertFalse(service.canCite(closure, "hit-unverified"));
        assertFalse(service.canCite(closure, "hit-short"));
        assertTrue(closure.frozenStatutes().isEmpty());
    }

    @Test
    void verifiedStatuteClosesAndAllowsCitation() {
        IssueCandidate issue = new IssueCandidate(
                "PAYMENT_DUE", List.of("F01"), List.of("1"), 20, List.of());

        DocumentPanelItem ok = new DocumentPanelItem();
        ok.setName("中华人民共和国民法典");
        ok.setArticleNo("第577条");
        ok.setContent("当事人一方不履行合同义务或者履行合同义务不符合约定的，应当承担继续履行、采取补救措施或者赔偿损失等违约责任。");
        ok.setRetrievalHitId("hit-law-577");
        ok.setEffectiveness("法律");
        ok.setTimeliness("现行有效");

        RetrievalClosure closure = service.resolve(
                issue, RetrievalClosureService.RetrievalSnapshot.of("run-1", List.of(ok), List.of()));

        assertEquals(RetrievalClosureStatus.CLOSED, closure.status());
        assertTrue(service.canCite(closure, "hit-law-577"));
        assertEquals(1, closure.frozenStatutes().size());
    }

    @Test
    void infrastructureFailureYieldsFailed() {
        IssueCandidate issue = new IssueCandidate(
                "DELIVERY_ACCEPTANCE", List.of("F02"), List.of(), 30, List.of());
        RetrievalClosure closure =
                service.resolve(issue, RetrievalClosureService.RetrievalSnapshot.failed("run-x"));
        assertEquals(RetrievalClosureStatus.FAILED, closure.status());
        assertFalse(closure.allowsCitation());
    }
}
