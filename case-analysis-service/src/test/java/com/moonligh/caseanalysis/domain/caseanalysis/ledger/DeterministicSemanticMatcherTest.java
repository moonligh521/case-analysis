package com.moonligh.caseanalysis.domain.caseanalysis.ledger;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.List;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.api.Test;

class DeterministicSemanticMatcherTest {

    private final DeterministicSemanticMatcher matcher = new DeterministicSemanticMatcher();

    @ParameterizedTest
    @CsvSource({
        "未交付,交付,ADVERSE",
        "尚未验收,验收,ADVERSE",
        "无人受伤,受伤,ADVERSE",
        "并非导致损害,导致,ADVERSE",
        "双方并非直接导致损害,导致,ADVERSE",
        "对方否认逾期,逾期,ADVERSE",
        "约定交付货物,交付,NONE",
        "合同约定验收后付款,验收,NONE",
        "原告要求付款,付款,NONE",
        "经检验无质量异议后验收合格,验收,SUPPORT",
        "不仅验收合格且已经交付,验收,SUPPORT"
    })
    void distinguishesOccurrenceFromNegationAndTerms(
            String text, String keyword, DeterministicSemanticMatcher.Relation expected) {
        assertEquals(expected, matcher.match(text, List.of(keyword)));
    }

    @Test
    void actualOccurrenceSupports() {
        assertEquals(
                DeterministicSemanticMatcher.Relation.SUPPORT,
                matcher.match("卖方于3月1日交付货物", List.of("交付")));
    }
}
