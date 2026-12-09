package com.moonligh.caseanalysis.infra.docparse;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import org.junit.jupiter.api.Test;

class CriticalSnippetHelperTest {

    @Test
    void summarizeKeepsWindowAroundCriticalClause() {
        String prefix = "甲".repeat(200);
        String text = prefix + "产品一经交付第2.1合作费用不予返还，但对无法使用的产品可以更换。" + "乙".repeat(200);
        String out = CriticalSnippetHelper.summarizePreferCritical(text, 80);
        assertTrue(out.contains("不予返还"), out);
    }

    @Test
    void containsCriticalMatchesIsoDate() {
        assertTrue(CriticalSnippetHelper.containsCritical("分层digest含2022-07-11"));
        assertFalse(CriticalSnippetHelper.containsCritical("分层digest无日期无金额"));
    }

    @Test
    void missingSnippetsWhenDigestDroppedClause() {
        List<String> pins = CriticalSnippetHelper.missingSnippets(
                List.of(new CriticalSnippetHelper.PageTextSource(
                        4, "双方确认产品一经交付合作费用不予返还。")),
                "只有标题没有关键句",
                6,
                72);
        assertFalse(pins.isEmpty());
        assertTrue(pins.get(0).contains("不予返还"));
    }
}
