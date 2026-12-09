package com.moonligh.caseanalysis.service.p01p02;

import static org.junit.jupiter.api.Assertions.assertEquals;

import com.moonligh.caseanalysis.domain.caseanalysis.enterprise.KnowledgeStatus;
import org.junit.jupiter.api.Test;

class FactStrengthPhraseTest {

    @Test
    void fivePhrasesNeverUpgrade() {
        assertEquals("已证明", FactStrengthPhrase.zh(KnowledgeStatus.CONFIRMED));
        assertEquals("已证明", FactStrengthPhrase.zh("PROVEN"));
        assertEquals("材料初步支持", FactStrengthPhrase.zh(KnowledgeStatus.MATERIAL_SUPPORTED));
        assertEquals("当事人主张", FactStrengthPhrase.zh(KnowledgeStatus.CLAIMED));
        assertEquals("待核", FactStrengthPhrase.zh(KnowledgeStatus.PENDING_VERIFY));
        assertEquals("待核", FactStrengthPhrase.zh(KnowledgeStatus.INFERRED));
        assertEquals("冲突", FactStrengthPhrase.zh(KnowledgeStatus.CONFLICTED));
        assertEquals("冲突", FactStrengthPhrase.zh("CONFLICTING"));
    }
}
