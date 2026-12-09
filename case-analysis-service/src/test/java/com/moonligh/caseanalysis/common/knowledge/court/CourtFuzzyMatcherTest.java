package com.moonligh.caseanalysis.common.knowledge.court;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import org.junit.jupiter.api.Test;

class CourtFuzzyMatcherTest {

    private static final CourtEntry HAIDIAN = new CourtEntry(
            1L,
            "北京市海淀区人民法院",
            "BASIC",
            "北京",
            List.of("海淀区人民法院", "海淀法院"),
            "北京市海淀区人民法院 海淀区人民法院 海淀法院",
            true);
    private static final CourtEntry TAIYUAN_INTERMEDIATE = new CourtEntry(
            2L,
            "山西省太原市中级人民法院",
            "INTERMEDIATE",
            "山西",
            List.of("太原市中级人民法院", "太原中院"),
            "山西省太原市中级人民法院 太原市中级人民法院 太原中院",
            true);
    private static final CourtEntry TAIYUAN_YINGZE = new CourtEntry(
            3L,
            "太原市迎泽区人民法院",
            "BASIC",
            "山西",
            List.of("迎泽区人民法院"),
            "太原市迎泽区人民法院 迎泽区人民法院",
            true);
    private static final CourtEntry DISABLED = new CourtEntry(
            4L,
            "已撤销人民法院",
            "BASIC",
            "北京",
            List.of(),
            "已撤销人民法院",
            false);

    @Test
    void haidianTokenHitsDistrictCourt() {
        assertTrue(CourtFuzzyMatcher.matches(HAIDIAN, "海淀"));
        assertTrue(CourtFuzzyMatcher.matches(HAIDIAN, "海淀法院"));
        assertTrue(CourtFuzzyMatcher.matches(HAIDIAN, "北京市海淀区人民法院"));
    }

    @Test
    void spacedTokensMustAllMatch() {
        assertTrue(CourtFuzzyMatcher.matches(HAIDIAN, "北京 海淀"));
        assertEquals(List.of(), CourtFuzzyMatcher.search(List.of(HAIDIAN, TAIYUAN_INTERMEDIATE), "北京 太原", 15));
    }

    @Test
    void exactNameRanksBeforeAliasHit() {
        List<CourtEntry> hits = CourtFuzzyMatcher.search(
                List.of(TAIYUAN_YINGZE, TAIYUAN_INTERMEDIATE), "太原市中级人民法院", 15);
        assertEquals("山西省太原市中级人民法院", hits.get(0).officialName());
    }

    @Test
    void resolveUsesOfficialNameOnlyWhenUnique() {
        List<CourtEntry> courts = List.of(HAIDIAN, TAIYUAN_INTERMEDIATE, TAIYUAN_YINGZE, DISABLED);
        assertEquals("北京市海淀区人民法院", CourtFuzzyMatcher.resolve(courts, "海淀").orElseThrow().officialName());
        assertTrue(CourtFuzzyMatcher.resolve(courts, "太原").isEmpty());
        assertTrue(CourtFuzzyMatcher.resolve(courts, "").isEmpty());
        assertTrue(CourtFuzzyMatcher.resolve(courts, "已撤销").isEmpty());
    }

    @Test
    void blankKeywordReturnsNoHits() {
        assertEquals(List.of(), CourtFuzzyMatcher.search(List.of(HAIDIAN), "  ", 15));
    }
}
