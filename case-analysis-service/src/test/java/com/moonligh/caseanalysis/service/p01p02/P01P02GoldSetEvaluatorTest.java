package com.moonligh.caseanalysis.service.p01p02;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.moonligh.caseanalysis.infra.docparse.LegalFieldType;
import com.moonligh.caseanalysis.infra.docparse.PageRecognizeStatus;
import com.moonligh.caseanalysis.infra.docparse.RecognizedPage;
import java.util.List;
import org.junit.jupiter.api.Test;

class P01P02GoldSetEvaluatorTest {

    @Test
    void contractDispute2MissingPaymentIsNotAiFailure() {
        P01P02GoldSet gold = P01P02GoldSet.load("p01p02/contract-dispute-2-gold.json");
        RecognizedPage page = RecognizedPage.builder()
                .pageNo(1)
                .status(PageRecognizeStatus.SUCCESS)
                .mergedText("甲方：酒泉某商贸有限公司 合同总价人民币1,280,000元 到货验收合格")
                .ocrConfidence(0.88)
                .build();
        List<MaterialFieldCandidate> extracted = new MaterialFieldCandidateExtractor()
                .extract("case-c2", "att-c2", "采购合同.pdf", List.of(page));

        P01P02QualityScorer.ScoreCard card = P01P02GoldSetEvaluator.score(gold, extracted, false);
        assertTrue(card.passed());
        assertEquals(35, card.materialCompletenessScore());
        assertFalse(card.hardDefects().contains("FACT_UPGRADE"));
    }

    @Test
    void highConfidenceWrongAmountCapsAt70() {
        P01P02GoldSet gold = P01P02GoldSet.load("p01p02/contract-dispute-2-gold.json");
        MaterialFieldCandidate wrong = new MaterialFieldCandidate();
        wrong.setFieldType(LegalFieldType.AMOUNT);
        wrong.setNormalizedValue("999");
        wrong.setFileName("采购合同.pdf");
        wrong.setPageNo(1);
        wrong.setQuote("合同总价999");
        wrong.setConfidence(0.92);
        P01P02QualityScorer.ScoreCard card = P01P02GoldSetEvaluator.score(gold, List.of(wrong), false);
        assertTrue(card.aiQualityScore() <= 70);
        assertTrue(card.hardDefects().contains("HIGH_CONFIDENCE_ERROR"));
    }

    @Test
    void treatingFileConfirmAsProvenIsHardDefect() {
        P01P02GoldSet gold = P01P02GoldSet.load("p01p02/contract-dispute-2-gold.json");
        P01P02QualityScorer.ScoreCard card = P01P02GoldSetEvaluator.score(gold, List.of(), true);
        assertTrue(card.hardDefects().contains("FACT_UPGRADE"));
        assertTrue(card.aiQualityScore() <= 70);
    }
}
