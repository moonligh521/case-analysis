package com.moonligh.caseanalysis.service.caseanalysis;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.moonligh.caseanalysis.domain.document.res.DocumentPanelItem;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.Test;

class CaseAnalysisCitationGateStatuteTest {

    @Test
    void stripsStatuteNotInHits() {
        CaseAnalysisCitationGate gate = new CaseAnalysisCitationGate();
        DocumentPanelItem hit = new DocumentPanelItem();
        hit.setName("中华人民共和国民法典");
        hit.setArticleNo("第577条");
        Set<String> keys = CaseAnalysisCitationGate.buildAllowedStatuteKeys(List.of(hit));
        String raw = "依据《中华人民共和国民法典》第577条及《不存在的法律》第999条处理。";
        String cleaned = gate.stripUnverifiedStatuteCites(raw, keys);
        assertTrue(cleaned.contains("民法典") && cleaned.contains("577"));
        assertTrue(cleaned.contains("引用未核验已删除"));
        assertFalse(cleaned.contains("第999条"));
    }
}
