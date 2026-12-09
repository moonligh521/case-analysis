package com.moonligh.caseanalysis.service.p01p02;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.moonligh.caseanalysis.infra.docparse.LegalFieldType;
import java.util.List;
import org.junit.jupiter.api.Test;

class P01P02EvalSampleFactoryTest {

    @Test
    void fileConfirmDoesNotCountAsMaterialCompleteOrProven() {
        MaterialConfirmationService confirm = new MaterialConfirmationService();
        MaterialFieldCandidate amount = field("c1", LegalFieldType.AMOUNT, "1280000", 0.9, "P0");
        confirm.replaceCandidates("att-e", List.of(amount));
        confirm.replacePageQualities("att-e", List.of(MaterialPageQuality.of(
                "att-e", 1, PageUsability.READABLE, 0.9, 0.9, List.of(), 3, "NONE", "h")));
        var snap = confirm.confirmFile("att-e", "v1", FileRelevance.RELATED, "lawyer", "稿");

        P01P02QualityScorer.EvalSample sample = P01P02EvalSampleFactory.fromSnapshot(snap);
        P01P02QualityScorer.ScoreCard card = new P01P02QualityScorer().score(sample);

        assertEquals(0, sample.factUpgradeErrors());
        assertTrue(sample.locatorAccuracy() >= 0.99);
        assertTrue(sample.materialCompleteness() < 0.5);
        assertFalse(card.hardDefects().contains("FACT_UPGRADE"));
        assertTrue(card.materialCompletenessScore() < 50);
    }

    @Test
    void missingLocatorCapsAccuracy() {
        MaterialFieldCandidate orphan = field("c2", LegalFieldType.PARTY_NAME, "甲公司", 0.4, "P0");
        orphan.setFileName(null);
        orphan.setQuote(null);
        orphan.setPageNo(0);
        MaterialConfirmationSnapshot snap = new MaterialConfirmationSnapshot(
                "att-e2", "v1", FileConfirmStatus.FILE_CONFIRMED, false, true, "READY_WITH_RISK",
                1, false, List.of(orphan), List.of(), "待核");
        P01P02QualityScorer.EvalSample sample = P01P02EvalSampleFactory.fromSnapshot(snap);
        assertTrue(sample.locatorAccuracy() < 0.2);
    }

    private static MaterialFieldCandidate field(
            String id, LegalFieldType type, String value, double confidence, String priority) {
        MaterialFieldCandidate c = new MaterialFieldCandidate();
        c.setCandidateId(id);
        c.setFileName("采购合同.pdf");
        c.setPageNo(1);
        c.setFieldType(type);
        c.setRawValue(value);
        c.setNormalizedValue(value);
        c.setQuote("原文 " + value);
        c.setConfidence(confidence);
        c.setReviewPriority(priority);
        c.setCandidateStatus(FieldCandidateStatus.CANDIDATE);
        return c;
    }
}
