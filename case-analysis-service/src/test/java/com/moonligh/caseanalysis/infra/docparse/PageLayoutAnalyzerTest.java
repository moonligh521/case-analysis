package com.moonligh.caseanalysis.infra.docparse;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.moonligh.caseanalysis.infra.ocr.OcrPromptStrategy;
import org.junit.jupiter.api.Test;

class PageLayoutAnalyzerTest {

    @Test
    void guessTableFromTabColumns() {
        PageLayoutAnalyzer.Guess g =
                PageLayoutAnalyzer.guessFromText("A\tB\tC\tD\n1\t物料\t2\t10\n2\tx\t3\t20");
        assertEquals(PageLayoutKind.TABLE, g.kind());
        assertTrue(g.confidence() >= 0.7);
        assertEquals(OcrPromptStrategy.TABLE, PageLayoutAnalyzer.toPromptStrategy(g.kind()));
    }

    @Test
    void guessFormFromKeyValueLines() {
        PageLayoutAnalyzer.Guess g = PageLayoutAnalyzer.guessFromText(
                "Tax ID: 123\nDate: 2024-01-01\nAmount: 100\nPayee: ACME");
        assertEquals(PageLayoutKind.FORM_RECEIPT, g.kind());
        assertEquals(OcrPromptStrategy.FORM, PageLayoutAnalyzer.toPromptStrategy(g.kind()));
    }

    @Test
    void guessTableFromInventoryHeaders() {
        PageLayoutAnalyzer.Guess g = PageLayoutAnalyzer.guessFromText(
                "科普设备采购清单及报价\n序号 产品名称 参数要求 单位 品牌及型号 数量 单价 合计");
        assertEquals(PageLayoutKind.TABLE, g.kind());
        assertTrue(PageLayoutAnalyzer.looksLikeTableHeaders(
                "序号 产品名称 单位 数量 单价 合计"));
    }
}
