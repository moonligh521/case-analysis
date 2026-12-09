package com.moonligh.caseanalysis.infra.docparse;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.moonligh.caseanalysis.infra.ocr.OcrProperties;
import java.util.List;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.apache.poi.xwpf.usermodel.XWPFDocument;
import org.apache.poi.xwpf.usermodel.XWPFTable;
import org.junit.jupiter.api.Test;

class OfficeFormatParsersTest {

    @Test
    void splitsLongTxtBySize() {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < 5000; i++) {
            sb.append('甲');
        }
        var sections = PlainTextSectionSplitter.splitTxt(sb.toString(), 3000);
        assertTrue(sections.size() >= 2);
    }

    @Test
    void splitsMdTableAsTableKind() {
        String md = "# 一、概述\n正文内容足够长一些。\n\n## 二、清单\n\n| a | b |\n| --- | --- |\n| 1 | 2 |\n";
        var sections = PlainTextSectionSplitter.splitMarkdown(md, 3000);
        assertTrue(sections.stream().anyMatch(s -> s.kind() == PageLayoutKind.TABLE), () -> sections.toString());
    }

    @Test
    void spreadsheetOneSectionPerSheet() throws Exception {
        try (XSSFWorkbook wb = new XSSFWorkbook()) {
            Sheet s1 = wb.createSheet("汇总");
            Row r = s1.createRow(0);
            r.createCell(0).setCellValue("金额");
            r.createCell(1).setCellValue("100");
            Sheet s2 = wb.createSheet("明细");
            s2.createRow(0).createCell(0).setCellValue("行1");
            OcrProperties props = new OcrProperties();
            var out = SpreadsheetSectionParser.parse(wb, props);
            assertEquals(2, out.sections().size());
            assertTrue(out.sections().get(0).label().contains("汇总"));
            assertEquals(PageLayoutKind.TABLE, out.sections().get(0).kind());
        }
    }

    @Test
    void wordParagraphAndTableBecomeSections() throws Exception {
        try (XWPFDocument doc = new XWPFDocument()) {
            doc.createParagraph().createRun().setText("合同正文条款甲方乙方。");
            XWPFTable table = doc.createTable(2, 2);
            table.getRow(0).getCell(0).setText("品名");
            table.getRow(0).getCell(1).setText("数量");
            table.getRow(1).getCell(0).setText("水泥");
            table.getRow(1).getCell(1).setText("10");
            var out = OfficeWordSectionParser.parse(doc, 2500, false, null);
            assertTrue(out.sections().size() >= 2);
            assertTrue(out.sections().stream().anyMatch(s -> s.kind() == PageLayoutKind.TABLE));
            assertTrue(out.sections().stream().anyMatch(s -> s.text().contains("合同正文")));
        }
    }

    @Test
    void stitchJoinsUnfinishedSentence() {
        List<RecognizedPage> pages = List.of(
                RecognizedPage.builder()
                        .pageNo(1)
                        .route(PageRoute.TEXT)
                        .status(PageRecognizeStatus.SUCCESS)
                        .mergedText("甲方应当在三十日内支付")
                        .build(),
                RecognizedPage.builder()
                        .pageNo(2)
                        .route(PageRoute.TEXT)
                        .status(PageRecognizeStatus.SUCCESS)
                        .mergedText("全部货款并交付验收。")
                        .build());
        var out = DocumentTextStitcher.stitch(pages);
        assertTrue(out.joins() >= 1);
        assertFalse(out.continuousText().contains("\n\n"));
        assertTrue(out.continuousText().contains("支付全部货款"));
    }

    @Test
    void recognizePlainProducesDigest() {
        // smoke via splitter only — full service covered elsewhere
        assertTrue(PlainTextSectionSplitter.splitTxt("原告张三诉被告李四。", 3000).size() == 1);
    }
}
