package com.moonligh.caseanalysis.infra.pkulaw;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

import java.util.List;
import org.junit.jupiter.api.Test;

class LawCitationParserTest {

    @Test
    void nestedBookTitleForJudicialInterpretation() {
        String raw = "《最高人民法院关于适用〈中华人民共和国民事诉讼法〉的解释》第二百七十一条";
        List<LawCitationParser.LawRow> rows = LawCitationParser.expand(raw);
        assertEquals(1, rows.size());
        assertEquals("最高人民法院关于适用〈中华人民共和国民事诉讼法〉的解释", rows.get(0).lawName());
        assertEquals("第二百七十一条", rows.get(0).articleNo());
        assertEquals(raw, rows.get(0).lawText());
    }

    @Test
    void splitsMultipleArticlesIntoIndependentRows() {
        String raw = "《中华人民共和国合同法》第一百零七条、第一百三十条、第一百五十九条";
        List<LawCitationParser.LawRow> rows = LawCitationParser.expand(raw);
        assertEquals(3, rows.size());
        assertEquals("第一百零七条", rows.get(0).articleNo());
        assertEquals("第一百三十条", rows.get(1).articleNo());
        assertEquals("第一百五十九条", rows.get(2).articleNo());
        assertEquals("《中华人民共和国合同法》第一百三十条", rows.get(1).lawText());
    }

    @Test
    void mergesParagraphOntoPreviousArticle() {
        String raw = "《中华人民共和国民事诉讼法》第二百零四条、第一款";
        List<LawCitationParser.LawRow> rows = LawCitationParser.expand(raw);
        assertEquals(1, rows.size());
        assertEquals("第二百零四条第一款", rows.get(0).articleNo());
    }

    @Test
    void splitsHashSeparatedCitations() {
        String raw = "《中华人民共和国民事诉讼法》第一百四十八条#^^#《中华人民共和国民法典》第五百七十七条";
        List<LawCitationParser.LawRow> rows = LawCitationParser.expand(raw);
        assertEquals(2, rows.size());
        assertEquals("中华人民共和国民事诉讼法", rows.get(0).lawName());
        assertEquals("中华人民共和国民法典", rows.get(1).lawName());
    }

    @Test
    void lawNameOnly() {
        List<LawCitationParser.LawRow> rows = LawCitationParser.expand("《中华人民共和国民法典》");
        assertEquals(1, rows.size());
        assertEquals("中华人民共和国民法典", rows.get(0).lawName());
        assertNull(rows.get(0).articleNo());
    }
}
