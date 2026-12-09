package com.moonligh.caseanalysis.infra.docparse;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.moonligh.caseanalysis.infra.ocr.OcrPromptStrategy;
import org.junit.jupiter.api.Test;

class PageLayoutClauseGuardTest {

    @Test
    void clausePageIsNotForcedTable() {
        String clause = "甲方：甲\n乙方：乙\n第一条 设备清单及报价文件详见附件\n第二条 合同价款及支付\n合计金额见合同";
        assertTrue(PageLayoutAnalyzer.looksLikeClausePage(clause));
        assertFalse(PageLayoutAnalyzer.looksLikeInventoryPage(clause));
        assertEquals(
                OcrPromptStrategy.DEFAULT,
                PageLayoutAnalyzer.toPromptStrategySafe(PageLayoutKind.TABLE, clause));
    }

    @Test
    void inventoryHeadersStayTable() {
        String inv = "科普设备采购清单及报价\n序号 产品名称 参数要求 单位 品牌及型号 数量 单价 合计";
        assertTrue(PageLayoutAnalyzer.looksLikeInventoryPage(inv));
        assertFalse(PageLayoutAnalyzer.looksLikeClausePage(inv));
        assertEquals(
                OcrPromptStrategy.TABLE,
                PageLayoutAnalyzer.toPromptStrategySafe(PageLayoutKind.TABLE, inv));
    }

    @Test
    void chatWithoutTimestampBecomesDefault() {
        assertEquals(
                OcrPromptStrategy.DEFAULT,
                PageLayoutAnalyzer.toPromptStrategySafe(PageLayoutKind.CHAT_SCREENSHOT, "采购合同书"));
    }

    @Test
    void emptyTextDoesNotDemoteRuledTable() {
        // 扫描表页常无原生字；有表线判出的 TABLE 不应因空文本被降级
        assertEquals(
                OcrPromptStrategy.TABLE,
                PageLayoutAnalyzer.toPromptStrategySafe(PageLayoutKind.TABLE, ""));
    }
}
