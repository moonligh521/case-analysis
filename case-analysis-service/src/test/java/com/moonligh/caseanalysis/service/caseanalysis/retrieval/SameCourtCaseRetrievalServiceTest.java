package com.moonligh.caseanalysis.service.caseanalysis.retrieval;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.moonligh.caseanalysis.domain.document.res.CaseStaff;
import com.moonligh.caseanalysis.domain.document.res.DocumentPanelItem;
import java.util.List;
import org.junit.jupiter.api.Test;

class SameCourtCaseRetrievalServiceTest {

    @Test
    void preferSameJudgeFallsBackWhenBelowMin() {
        DocumentPanelItem a = withJudge("同法官案", "张三");
        DocumentPanelItem b = withJudge("同院案", "李四");
        List<DocumentPanelItem> out = SameCourtCaseRetrievalService.preferSameJudge(
                List.of(a, b), "张三", 2, 5);
        assertEquals(2, out.size());
    }

    @Test
    void preferSameJudgeKeepsJudgeFirstWhenEnough() {
        DocumentPanelItem a = withJudge("A", "张三");
        DocumentPanelItem b = withJudge("B", "张三");
        DocumentPanelItem c = withJudge("C", "李四");
        List<DocumentPanelItem> out = SameCourtCaseRetrievalService.preferSameJudge(
                List.of(c, a, b), "张三", 2, 3);
        assertEquals(3, out.size());
        assertEquals("A", out.get(0).getTitle());
        assertEquals("B", out.get(1).getTitle());
        assertEquals("C", out.get(2).getTitle());
        assertTrue(CourtJudgeMatch.sameJudge("张三", out.get(0)));
    }

    private static DocumentPanelItem withJudge(String title, String judge) {
        DocumentPanelItem item = DocumentPanelItem.referenceCase(title, "（2024）晋01民初" + title + "号", "摘要", null);
        item.setStaff(List.of(CaseStaff.of(CaseStaff.ROLE_PRESIDING, judge)));
        return item;
    }
}
