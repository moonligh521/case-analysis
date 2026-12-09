package com.moonligh.caseanalysis.service.p01p02;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.moonligh.caseanalysis.infra.docparse.PageQualityProfile;
import com.moonligh.caseanalysis.infra.docparse.PageRecognizeStatus;
import com.moonligh.caseanalysis.infra.docparse.RecognizedPage;
import java.util.List;
import org.junit.jupiter.api.Test;

class MaterialPageQualityEvaluatorTest {

    private final MaterialPageQualityEvaluator evaluator = new MaterialPageQualityEvaluator();

    @Test
    void marksBlankAndLowOcrWithoutBlocking() {
        List<MaterialPageQuality> qualities = evaluator.evaluate("att-1", List.of(
                page(1, PageRecognizeStatus.SUCCESS, "甲方：合肥青梅科技有限公司 合同总价人民币100万元", 0.92),
                page(2, PageRecognizeStatus.SUCCESS, "   ", 0.1),
                page(3, PageRecognizeStatus.UNREADABLE, "", 0.05)));

        assertEquals(3, qualities.size());
        assertEquals(PageUsability.READABLE, qualities.get(0).usability());
        assertEquals(PageUsability.BLANK, qualities.get(1).usability());
        assertEquals(PageUsability.UNREADABLE, qualities.get(2).usability());
        assertTrue(qualities.get(1).qualityFlags().contains("BLANK"));
        assertTrue(qualities.stream().noneMatch(q -> q.blocksAnalysis()));
    }

    @Test
    void detectsDuplicateAndMissingPage() {
        String same = "本合同一式两份，甲乙双方各执一份。";
        List<MaterialPageQuality> qualities = evaluator.evaluate("att-1", List.of(
                page(1, PageRecognizeStatus.SUCCESS, same, 0.8),
                page(2, PageRecognizeStatus.SUCCESS, same, 0.8),
                page(4, PageRecognizeStatus.SUCCESS, "第三条 付款", 0.7)));

        assertEquals(PageUsability.DUPLICATE, qualities.get(1).usability());
        assertTrue(qualities.stream().anyMatch(q -> q.qualityFlags().contains("POSSIBLE_MISSING_PAGE")));
    }

    @Test
    void raisesP0WhenAmountOrPartyPageHasLowOcr() {
        RecognizedPage amountPage = RecognizedPage.builder()
                .pageNo(2)
                .status(PageRecognizeStatus.SUCCESS)
                .mergedText("合同总价人民币 1,280,000 元整")
                .ocrConfidence(0.41)
                .qualityProfile(PageQualityProfile.builder()
                        .pageNo(2)
                        .qualityFlags(List.of("BLUR"))
                        .build())
                .build();

        MaterialPageQuality quality = evaluator.evaluate("att-1", List.of(amountPage)).get(0);
        assertEquals(PageUsability.LOW_QUALITY, quality.usability());
        assertEquals("P0", quality.reviewPriority());
        assertFalse(quality.blocksAnalysis());
    }

    private static RecognizedPage page(int no, PageRecognizeStatus status, String text, double ocr) {
        return RecognizedPage.builder()
                .pageNo(no)
                .status(status)
                .mergedText(text)
                .ocrConfidence(ocr)
                .build();
    }
}
