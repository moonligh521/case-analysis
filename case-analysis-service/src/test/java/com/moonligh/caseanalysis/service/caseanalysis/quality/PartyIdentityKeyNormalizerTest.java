package com.moonligh.caseanalysis.service.caseanalysis.quality;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;

import org.junit.jupiter.api.Test;

class PartyIdentityKeyNormalizerTest {

    @Test
    void stripsCorpSuffixAndContextWords() {
        assertEquals(
                PartyIdentityKeyNormalizer.normalize("甲方苏州创科有限公司"),
                PartyIdentityKeyNormalizer.normalize("苏州创科"));
    }

    @Test
    void doesNotCollapseDifferentStems() {
        assertNotEquals(
                PartyIdentityKeyNormalizer.normalize("苏州有限公司"),
                PartyIdentityKeyNormalizer.normalize("合肥有限公司"));
    }

    @Test
    void idempotencyKeyStable() {
        String a = PartyIdentityKeyNormalizer.idempotencyKey("s", "r1", "苏州创科", "", "UNKNOWN");
        String b = PartyIdentityKeyNormalizer.idempotencyKey("s", "r1", "苏州创科", "", "UNKNOWN");
        assertEquals(a, b);
        assertEquals(64, a.length());
    }
}
