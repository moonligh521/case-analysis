package com.moonligh.caseanalysis.analysis;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import org.junit.jupiter.api.Test;

class PublishedAnalysisSnapshotServiceTest {

    @Test
    void loadPublishedRejectsBlockedAndMatterMismatch() {
        InMemoryCaseAnalysisFacade facade = new InMemoryCaseAnalysisFacade();
        facade.publish(new PublishedCaseResult(
                "t1",
                "m1",
                "sess-ok",
                3,
                "买卖合同纠纷",
                CaseTypeProfile.CONTRACT,
                P11FailClosedPolicy.PASSED,
                "ok",
                List.of(new PublishedFactProjection("F-1", "PARTY", "张三", "PLAINTIFF", "CONFIRMED", List.of())),
                List.of("偿还借款"),
                List.of()));
        facade.publish(new PublishedCaseResult(
                "sess-blocked",
                1,
                "买卖合同纠纷",
                CaseTypeProfile.CONTRACT,
                P11FailClosedPolicy.BLOCKED,
                "blocked"));

        PublishedAnalysisSnapshotService service = new PublishedAnalysisSnapshotService(facade);

        assertTrue(service.loadPublished("t1", "m1", "sess-ok", 3).isPresent());
        assertTrue(service.loadPublished("t1", "m-other", "sess-ok", 3).isEmpty());
        assertTrue(service.loadPublished("t1", "m1", "sess-ok", 9).isEmpty());
        assertTrue(service.loadPublished("t1", "m1", "sess-blocked", null).isEmpty());
        assertEquals("张三", service.loadPublished("t1", "m1", "sess-ok", null).orElseThrow().facts().get(0).value());
    }
}
