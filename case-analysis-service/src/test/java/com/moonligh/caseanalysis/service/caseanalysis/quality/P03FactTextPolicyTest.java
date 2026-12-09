package com.moonligh.caseanalysis.service.caseanalysis.quality;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class P03FactTextPolicyTest {

    @Test
    void rejectsAttachmentChromeOnly() {
        assertFalse(P03FactTextPolicy.isMeaningfulEvidence("【附件：验收单.pdf｜第 11/25 页】"));
        assertTrue(P03FactTextPolicy.isAttachmentChromeOnly("【附件：验收单.pdf｜第 11/25 页】"));
    }

    @Test
    void acceptsChromeWithBusinessContent() {
        assertTrue(P03FactTextPolicy.isMeaningfulEvidence(
                "【附件：验收单.pdf｜第 1/25 页】部分设备资料缺失"));
        assertEquals("部分设备资料缺失",
                P03FactTextPolicy.stripAttachmentChrome("【附件：验收单.pdf｜第 1/25 页】部分设备资料缺失"));
    }

    @Test
    void acceptsSubstantialEvidence() {
        assertTrue(P03FactTextPolicy.isMeaningfulEvidence("2022年8月29日货物到货验收完成"));
    }

    @Test
    void hasBusinessSignalForShortText() {
        assertTrue(P03FactTextPolicy.hasBusinessSignal("资料缺失"));
        assertFalse(P03FactTextPolicy.hasBusinessSignal("第1页"));
    }

    @Test
    void normalizeForDedupStripsChromeAndPunctuation() {
        String a = P03FactTextPolicy.normalizeForDedup("【附件：x.pdf】部分设备资料缺失");
        String b = P03FactTextPolicy.normalizeForDedup("部分设备资料缺失");
        assertEquals(a, b);
    }

    @Test
    void weakAcceptanceLabels() {
        assertTrue(P03FactTextPolicy.isWeakAcceptanceLabel("验收单位签章："));
        assertTrue(P03FactTextPolicy.isWeakAcceptanceLabel("验收单位：合肥某公司"));
        assertFalse(P03FactTextPolicy.isWeakAcceptanceLabel("验收单位：合肥某公司；验收时间：2022年9月24日"));
    }
}
