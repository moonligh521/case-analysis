package com.moonligh.caseanalysis.infra.docparse;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class PageLayoutAnalyzerChatGuardTest {

    @Test
    void plainContractIsNotChat() {
        String contract =
                "一、合作期限 1.本合同自签订之日起生效。二、费用结算见附件说明。三、双方权利义务条款应予遵守并完整履行。";
        PageLayoutAnalyzer.Guess g = PageLayoutAnalyzer.guessFromText(contract);
        assertEquals(PageLayoutKind.PLAIN_TEXT, g.kind());
    }

    @Test
    void multiTimestampShortLinesLookLikeChat() {
        String chat = "10:07 hello\n10:08 ok\n10:09 thanks\nshort\nline";
        PageLayoutAnalyzer.Guess g = PageLayoutAnalyzer.guessFromText(chat);
        assertEquals(PageLayoutKind.CHAT_SCREENSHOT, g.kind());
    }

    @Test
    void contractBodyIsNotChatEvenWithWeakNoise() {
        String contract =
                "甲方：甲公司\n乙方：乙公司\n第一条 设备清单及报价\n第二条 合同价款及支付\n本合同自签订之日起生效。";
        assertTrue(PageLayoutAnalyzer.looksLikeContractBody(contract));
        PageLayoutAnalyzer.Guess g = PageLayoutAnalyzer.guessFromText(contract);
        assertEquals(PageLayoutKind.PLAIN_TEXT, g.kind());
        PageLayoutAnalyzer.Guess demoted = PageLayoutAnalyzer.demoteSpuriousChat(
                new PageLayoutAnalyzer.Guess(PageLayoutKind.CHAT_SCREENSHOT, 0.6), contract, g);
        assertEquals(PageLayoutKind.PLAIN_TEXT, demoted.kind());
    }

    @Test
    void imageChatWithoutTimestampsIsDemoted() {
        PageLayoutAnalyzer.Guess demoted = PageLayoutAnalyzer.demoteSpuriousChat(
                new PageLayoutAnalyzer.Guess(PageLayoutKind.CHAT_SCREENSHOT, 0.6),
                "",
                new PageLayoutAnalyzer.Guess(PageLayoutKind.UNKNOWN, 0.2));
        assertEquals(PageLayoutKind.UNKNOWN, demoted.kind());
    }
}
