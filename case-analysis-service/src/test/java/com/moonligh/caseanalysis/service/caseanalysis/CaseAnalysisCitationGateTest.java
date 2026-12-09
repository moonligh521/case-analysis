package com.moonligh.caseanalysis.service.caseanalysis;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.Set;
import org.junit.jupiter.api.Test;

class CaseAnalysisCitationGateTest {

    @Test
    void scrubRemovesCaseNoBesideDeletedPlaceholder() {
        CaseAnalysisCitationGate gate = new CaseAnalysisCitationGate();
        String raw = "参考（引用未核验已删除）（2023）浙0113民初7167号，法院支持尾款。";
        String cleaned = gate.scrubDeletedPlaceholders(raw, Set.of());
        assertTrue(cleaned.contains("引用未核验已删除"));
        assertFalse(cleaned.contains("浙0113"));
    }
}
