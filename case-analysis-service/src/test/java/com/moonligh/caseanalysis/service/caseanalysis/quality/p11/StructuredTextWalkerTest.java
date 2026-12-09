package com.moonligh.caseanalysis.service.caseanalysis.quality.p11;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

class StructuredTextWalkerTest {
    @Test
    void recursivelyReadsTextButSkipsIdsAndSourceMetadata() {
        Object row = Map.of(
                "issueId", "issue-secret-70%",
                "conditions", List.of(Map.of("text", "付款条件已成就")),
                "nextActions", new Object[] {"核对责任比例30%", Map.of("label", "补充材料")},
                "sourceRefs", List.of(Map.of("quote", "来源金额999元")));

        String text = StructuredTextWalker.text(row);

        assertTrue(text.contains("付款条件已成就"));
        assertTrue(text.contains("核对责任比例30%"));
        assertTrue(text.contains("补充材料"));
        assertFalse(text.contains("issue-secret"));
        assertFalse(text.contains("999元"));
    }

    @Test
    void assertionModeSeparatesResultAssertionsFromQuotedArguments() {
        Object row = Map.of(
                "conclusion", "责任比例仍待核验",
                "conditions", List.of(Map.of("text", "条件成就后处理")),
                "nextActions", new Object[] {"补充鉴定"},
                "partyArguments", Map.of("claimant", "应支付并赔偿20万元"),
                "opposingClaim", "责任比例80%",
                "respondent", "医学参与度30%",
                "userQuote", "赔偿金额20万元",
                "points", List.of(Map.of(
                        "body", "本院仅确认损害事实",
                        "sourceQuote", "鉴定认定参与度90%")));

        String text = StructuredTextWalker.assertionText("opinion", row);

        assertTrue(text.contains("责任比例仍待核验"));
        assertTrue(text.contains("条件成就后处理"));
        assertTrue(text.contains("补充鉴定"));
        assertTrue(StructuredTextWalker.assertionText(
                "extend", Map.of("action", "核实责任事实")).contains("核实责任事实"));
        assertTrue(text.contains("本院仅确认损害事实"));
        assertFalse(text.contains("应支付"));
        assertFalse(text.contains("20万元"));
        assertFalse(text.contains("80%"));
        assertFalse(text.contains("30%"));
        assertFalse(text.contains("90%"));
    }
}
