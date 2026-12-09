package com.moonligh.caseanalysis.infra.causecatalog;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;

import org.junit.jupiter.api.Test;

class CauseLitigationNoiseTest {

    @Test
    void stripsPreservationInsuranceFeeBeforeInsuranceFeeTokenRemains() {
        String raw = "原告请求支付货款并承担保全保险费、律师费、诉讼费";
        String cleaned = CauseLitigationNoise.strip(CaseCauseSelector.normalize(raw));
        assertFalse(cleaned.contains("保险"));
        assertFalse(cleaned.contains("律师"));
        assertFalse(cleaned.contains("诉讼费"));
        assertEquals(CaseCauseSelector.normalize("原告请求支付货款并承担"), cleaned);
    }

    @Test
    void emptySafe() {
        assertEquals("", CauseLitigationNoise.strip(null));
        assertEquals("", CauseLitigationNoise.strip(""));
    }
}
