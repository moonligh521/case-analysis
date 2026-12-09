package com.moonligh.caseanalysis.infra.rag;

import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.api.Test;

class ChineseArticleNumbersTest {

    @Test
    void toDigits_arabicAndChinese() {
        assertEquals("675", ChineseArticleNumbers.toDigits("第675条"));
        assertEquals("675", ChineseArticleNumbers.toDigits("六百七十五"));
        assertEquals("15", ChineseArticleNumbers.toDigits("十五"));
    }

    @Test
    void toChinese_roundTripCommon() {
        assertEquals("六百七十五", ChineseArticleNumbers.toChinese(675));
        assertEquals("十五", ChineseArticleNumbers.toChinese(15));
    }
}
