package com.moonligh.caseanalysis.infra.docparse;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import org.junit.jupiter.api.Test;

class LegalFieldAnalyzerTest {
    @Test
    void extractsRiskFieldsWithoutSilentlyCorrectingSource() {
        RecognizedPage page = RecognizedPage.builder().pageNo(2).status(PageRecognizeStatus.SUCCESS)
                .mergedText("（2026）京0105民初123号，人民币1,000,000元，2026年8月24日")
                .ocrEngine("paddle").ocrConfidence(.8).build();
        List<LegalFieldCandidate> fields = LegalFieldAnalyzer.analyze(List.of(page));
        assertEquals(3, fields.size());
        LegalFieldCandidate amount = fields.stream().filter(f -> f.getType() == LegalFieldType.AMOUNT).findFirst().orElseThrow();
        assertTrue(amount.isRequiresReview());
        assertEquals(null, amount.getCorrectedValue());
    }
}
