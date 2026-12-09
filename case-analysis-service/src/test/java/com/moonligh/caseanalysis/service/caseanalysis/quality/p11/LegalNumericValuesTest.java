package com.moonligh.caseanalysis.service.caseanalysis.quality.p11;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.Test;

class LegalNumericValuesTest {
    @Test
    void normalizesAllPercentagesAndMoneyWithoutCrossMatchingUnits() {
        var values = LegalNumericValues.from(Map.of(
                "conclusion", "责任比例30.00%，损失1.20万元",
                "conditions", List.of("另有责任份额70%", "交通费30元", "赔偿1,200.0元")));

        assertEquals(Set.of(new BigDecimal("30"), new BigDecimal("70")), values.percentages());
        assertEquals(Set.of(
                new BigDecimal("12000"),
                new BigDecimal("30"),
                new BigDecimal("1200")), values.money());
    }

    @Test
    void readsPlainNumericStructuredAmountFields() {
        var values = LegalNumericValues.from(Map.of(
                "amount", "120000.00",
                "details", Map.of("compensationAmount", 3000)));

        assertEquals(Set.of(new BigDecimal("120000"), new BigDecimal("3000")), values.money());
        assertEquals(Set.of(), values.percentages());
    }
}
