package com.moonligh.caseanalysis.service.caseanalysis.quality;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.moonligh.caseanalysis.domain.caseanalysis.model.AttachmentCriticalSnippet;
import com.moonligh.caseanalysis.domain.caseanalysis.model.AttachmentSyncPack;
import com.moonligh.caseanalysis.domain.caseanalysis.req.SyncRunReq;
import java.util.List;
import org.junit.jupiter.api.Test;

class AttachmentDigestBuilderTest {

    @Test
    void extractsPaymentTermsFromConfirmedContractWhenKeyFactsFieldIsAbsent() {
        String text = "第二条 合同价款及支付\n3. 费用支付\n- 3.1、本合同签订后，项目方支付30%且开票后7个工作日内支付合同价款30%；\n"
                + "3.2到货初验合格、开票后7个工作日内支付30%；3.3终验后支付37%；3.4剩余3%作为质量保证金。";
        String extracted = AttachmentDigestBuilder.extractContractTerms(text);
        assertTrue(extracted.contains("3.1"));
        assertTrue(extracted.contains("37%"));
    }

    @Test
    void usableKeyFactsSkipsDuplicateSnippets() {
        AttachmentSyncPack pack = new AttachmentSyncPack();
        pack.setFileName("催款表.xlsx");
        pack.setSource("KEY_FACTS");
        pack.setBody("【证据：催款表.xlsx｜关键信息】\n【交易/金额】合计 1,234,567.00 元\n【主体】甲方某某公司");
        AttachmentCriticalSnippet snip = new AttachmentCriticalSnippet();
        snip.setText("合计 1,234,567.00 元");
        pack.setCriticalSnippets(List.of(snip));

        SyncRunReq req = new SyncRunReq();
        req.setAttachmentPacks(List.of(pack));

        List<String> digests = AttachmentDigestBuilder.build(req);
        assertEquals(1, digests.size());
        String item = digests.get(0);
        assertTrue(item.contains("1,234,567.00"));
        assertEquals(1, item.split("1,234,567\\.00", -1).length - 1);
    }

    @Test
    void confirmedExcerptAlsoSkipsSnippetStack() {
        AttachmentSyncPack pack = new AttachmentSyncPack();
        pack.setFileName("验收单.pdf");
        pack.setSource("KEY_FACTS+CONFIRMED_EXCERPT");
        pack.setBody("【证据：验收单.pdf｜确认稿摘要】\n付款条件：货到验收后 30 日内支付");
        AttachmentCriticalSnippet snip = new AttachmentCriticalSnippet();
        snip.setText("货到验收后 30 日内支付");
        pack.setCriticalSnippets(List.of(snip));

        SyncRunReq req = new SyncRunReq();
        req.setAttachmentPacks(List.of(pack));
        String item = AttachmentDigestBuilder.build(req).get(0);
        assertTrue(item.contains("付款条件"));
        assertEquals(1, item.split("货到验收后 30 日内支付", -1).length - 1);
    }

    @Test
    void compactPreferHardFactsKeepsMoneyLine() {
        String soft = "封面说明\n无关目录\n".repeat(40);
        String hard = "合同价款共计 880,000.00 元，付款方式见第 5 条";
        String content = soft + hard + "\n" + soft;
        String out = AttachmentDigestBuilder.compactPreferHardFacts(content, 200);
        assertTrue(out.contains("880,000.00"));
        assertTrue(out.length() <= 201);
        assertTrue(out.indexOf("880,000.00") < out.indexOf("封面说明") || !out.contains("封面说明"));
    }

    @Test
    void extractsPaymentTermsFromLongContractKeyFactsBeforeCompaction() {
        String body = "{\"party\":\"甲乙双方\",\"transaction\":{\"paymentTerms\":[{\"text\":\"合同签订后项目方支付30%且开票后7日支付30%\"},{\"text\":\"验收合格且项目方支付97%后支付37%\"},{\"text\":\"质保期12个月后支付3%\"}]}}";
        String terms = AttachmentDigestBuilder.extractContractTerms(body);
        assertTrue(terms.contains("30%"));
        assertTrue(terms.contains("37%"));
        assertTrue(terms.contains("质保期"));
    }
}
