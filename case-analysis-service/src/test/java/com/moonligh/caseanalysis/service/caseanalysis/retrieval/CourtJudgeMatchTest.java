package com.moonligh.caseanalysis.service.caseanalysis.retrieval;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.moonligh.caseanalysis.domain.document.res.CaseStaff;
import com.moonligh.caseanalysis.domain.document.res.DocumentPanelItem;
import java.util.List;
import org.junit.jupiter.api.Test;

class CourtJudgeMatchTest {

    @Test
    void sameCourtAllowsMutualContainment() {
        assertTrue(CourtJudgeMatch.sameCourt("太原中院", "太原市中级人民法院"));
        assertTrue(CourtJudgeMatch.sameCourt("太原市中级人民法院", "太原市中级人民法院"));
        assertFalse(CourtJudgeMatch.sameCourt("太原市中级人民法院", "上海市第一中级人民法院"));
    }

    @Test
    void sameJudgeMatchesStaffName() {
        DocumentPanelItem item = DocumentPanelItem.referenceCase("案", "（2024）1号", "摘要", null);
        item.setStaff(List.of(CaseStaff.of(CaseStaff.ROLE_PRESIDING, "张三")));
        assertTrue(CourtJudgeMatch.sameJudge("张三", item));
        assertFalse(CourtJudgeMatch.sameJudge("李四", item));
    }
}
