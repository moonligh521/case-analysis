package com.moonligh.caseanalysis.service.caseanalysis;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.moonligh.caseanalysis.domain.caseanalysis.model.AttachmentCriticalSnippet;
import com.moonligh.caseanalysis.domain.caseanalysis.model.AttachmentSyncPack;
import com.moonligh.caseanalysis.domain.caseanalysis.req.SyncRunReq;
import com.moonligh.caseanalysis.infra.caseanalysis.CaseAnalysisSyncProperties;
import java.util.List;
import org.junit.jupiter.api.Test;

/**
 * SyncPayloadAssembler 单测：packs 优先、兼容 texts、总预算。
 */
class SyncPayloadAssemblerTest {

    @Test
    void packsPreferredOverRawTexts() {
        CaseAnalysisSyncProperties props = new CaseAnalysisSyncProperties();
        props.setAllowRawAttachmentTexts(false);
        props.setUserBudgetChars(2000);
        props.setSummaryReserveChars(200);
        props.setPerPackMinChars(100);
        SyncPayloadAssembler assembler = new SyncPayloadAssembler(props);

        SyncRunReq req = new SyncRunReq();
        req.setSummary("案情概要");
        req.setAnalysisFocus("货款");
        req.setOurRole("原告");
        req.setGoal("请求支付货款");
        AttachmentSyncPack pack = new AttachmentSyncPack();
        pack.setFileName("欠条.pdf");
        pack.setBody("借款10万元，2024-01-01到期");
        pack.setQuality("OK");
        pack.setSource("DIGEST");
        AttachmentCriticalSnippet snip = new AttachmentCriticalSnippet();
        snip.setType("AMOUNT");
        snip.setText("10万元");
        pack.setCriticalSnippets(List.of(snip));
        req.setAttachmentPacks(List.of(pack));
        req.setAttachmentTexts(List.of("这段原文不应出现在输出里" + "X".repeat(5000)));

        String out = assembler.assemble(req);
        assertTrue(out.contains("欠条.pdf"));
        assertTrue(out.contains("10万元"));
        assertTrue(out.contains("我方角色：原告"));
        assertTrue(out.contains("分析目标：请求支付货款"));
        assertFalse(out.contains("这段原文不应出现在输出里"));
    }

    @Test
    void dropsOverflowCriticalSnippetsWithoutException() {
        CaseAnalysisSyncProperties props = new CaseAnalysisSyncProperties();
        props.setUserBudgetChars(240);
        props.setSummaryReserveChars(40);
        props.setPerPackMinChars(55);
        props.setCriticalReserveRatio(0.2);
        SyncPayloadAssembler assembler = new SyncPayloadAssembler(props);

        SyncRunReq req = new SyncRunReq();
        req.setSummary("短摘要");
        AttachmentSyncPack pack = new AttachmentSyncPack();
        pack.setAttachmentId("att-overflow");
        pack.setFileName("合同.pdf");
        pack.setQuality("OK");
        pack.setSource("DIGEST");
        pack.setBody("正文占位");
        List<AttachmentCriticalSnippet> snippets = new java.util.ArrayList<>();
        for (int i = 1; i <= 4; i++) {
            AttachmentCriticalSnippet snip = new AttachmentCriticalSnippet();
            snip.setType("AMOUNT");
            snip.setText("金额片段" + i + "：" + "X".repeat(35));
            snippets.add(snip);
        }
        pack.setCriticalSnippets(snippets);
        req.setAttachmentPacks(List.of(pack));

        String out = assembler.assemble(req);
        assertTrue(out.contains("合同.pdf"));
        assertTrue(out.contains("金额片段1") || out.contains("[AMOUNT]"));
        assertFalse(out.contains("金额片段4"));
    }

    @Test
    void respectsTotalBudget() {
        CaseAnalysisSyncProperties props = new CaseAnalysisSyncProperties();
        props.setUserBudgetChars(800);
        props.setSummaryReserveChars(100);
        props.setPerPackMinChars(80);
        props.setCriticalReserveRatio(0.25);
        SyncPayloadAssembler assembler = new SyncPayloadAssembler(props);
        SyncRunReq req = new SyncRunReq();
        req.setSummary("短摘要");
        AttachmentSyncPack pack = new AttachmentSyncPack();
        pack.setFileName("大.pdf");
        pack.setBody("B".repeat(5000));
        pack.setQuality("OK");
        pack.setSource("DIGEST");
        req.setAttachmentPacks(List.of(pack));
        String out = assembler.assemble(req);
        assertTrue(out.length() <= 900); // 允许少量标记开销
    }

    @Test
    void materialSpiRequiresConfirmedOcrArtifactRevision() {
        CaseAnalysisSyncProperties props = new CaseAnalysisSyncProperties();
        props.setMaterialSpiEnabled(true);
        SyncPayloadAssembler assembler = new SyncPayloadAssembler(props);
        SyncRunReq req = new SyncRunReq();
        req.setSummary("合同纠纷");
        AttachmentSyncPack pack = new AttachmentSyncPack();
        pack.setAttachmentId("att-contract");
        pack.setFileName("采购合同.pdf");
        pack.setBody("页段原子事实已持久化");
        pack.setFactPackJson("{\"facts\":[]}");
        req.setAttachmentPacks(List.of(pack));

        IllegalArgumentException ex = org.junit.jupiter.api.Assertions.assertThrows(
                IllegalArgumentException.class, () -> assembler.assemble(req));
        org.junit.jupiter.api.Assertions.assertTrue(ex.getMessage().contains("MaterialArtifact"));

        pack.setOcrArtifactRevision("ocr:1");
        String out = assembler.assemble(req);
        assertTrue(out.contains("采购合同.pdf"));
    }
}
