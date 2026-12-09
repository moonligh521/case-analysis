package com.moonligh.caseanalysis.infra.docparse;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import org.junit.jupiter.api.Test;

class OcrEvaluatorTest {
    @Test void detectsOneMissingZeroInAmount(){
        OcrEvaluationMetrics m=OcrEvaluator.evaluate("人民币1,000,000元"," 人民币100,000元");
        assertTrue(m.getCharacterErrorRate()>0);assertEquals(0,m.getAmountAccuracy());
    }
    @Test void identicalTextHasZeroCer(){assertEquals(0,OcrEvaluator.evaluate("甲方\n乙方","甲方\n乙方").getCharacterErrorRate());}
}
