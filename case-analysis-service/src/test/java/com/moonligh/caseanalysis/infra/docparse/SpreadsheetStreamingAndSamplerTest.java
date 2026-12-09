package com.moonligh.caseanalysis.infra.docparse;

import static org.junit.jupiter.api.Assertions.assertTrue;

import com.moonligh.caseanalysis.infra.ocr.OcrProperties;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.junit.jupiter.api.Test;

class SpreadsheetStreamingAndSamplerTest {

    @Test
    void samplerKeepsImportantMidRows() {
        SpreadsheetRowSampler sampler = new SpreadsheetRowSampler(2, 2, 3, 500, 40);
        sampler.offer("表头A\t表头B");
        sampler.offer("列说明\t备注");
        for (int i = 0; i < 50; i++) {
            sampler.offer("噪声行" + i + "\txxx");
        }
        sampler.offer("应付金额\t￥128000元\t2024年1月1日");
        sampler.offer("噪声尾前\tyyy");
        sampler.offer("尾1\tz1");
        sampler.offer("尾2\tz2");
        SpreadsheetRowSampler.FinishResult fin = sampler.finish();
        String body = fin.buildBody(10);
        assertTrue(body.contains("应付金额") || body.contains("128000"), body);
        assertTrue(body.contains("尾2"), body);
        assertTrue(body.contains("表头A"), body);
    }

    @Test
    void streamingXlsxParsesLargeSheetWithoutDom() throws Exception {
        byte[] bytes;
        try (XSSFWorkbook wb = new XSSFWorkbook();
                ByteArrayOutputStream bos = new ByteArrayOutputStream()) {
            Sheet s = wb.createSheet("催款");
            Row h = s.createRow(0);
            h.createCell(0).setCellValue("日期");
            h.createCell(1).setCellValue("金额");
            for (int i = 1; i <= 300; i++) {
                Row r = s.createRow(i);
                r.createCell(0).setCellValue("2024-01-" + (i % 28 + 1));
                r.createCell(1).setCellValue(i == 150 ? "催款金额 99999元" : ("噪声" + i));
            }
            wb.write(bos);
            bytes = bos.toByteArray();
        }
        OcrProperties props = new OcrProperties();
        props.setExcelHeadRows(5);
        props.setExcelTailRows(3);
        props.setExcelMidKeepRows(5);
        props.setExcelFullRows(50);
        props.setExcelMaxScanRows(400);
        var out = SpreadsheetStreamingXlsxParser.parse(new ByteArrayInputStream(bytes), props);
        assertTrue(out.sections().size() == 1);
        String text = out.sections().get(0).text();
        assertTrue(text.contains("日期"), text);
        assertTrue(text.contains("99999") || text.contains("催款"), text);
    }

    @Test
    void workbookParserUsesSampler() throws Exception {
        try (XSSFWorkbook wb = new XSSFWorkbook()) {
            Sheet s = wb.createSheet("明细");
            for (int i = 0; i < 250; i++) {
                Row r = s.createRow(i);
                r.createCell(0).setCellValue(i == 0 ? "序号" : ("行" + i));
                if (i == 120) {
                    r.createCell(1).setCellValue("合同编号 HT-001 金额10000元");
                }
            }
            OcrProperties props = new OcrProperties();
            props.setExcelHeadRows(10);
            props.setExcelTailRows(5);
            props.setExcelMidKeepRows(8);
            props.setExcelFullRows(40);
            var out = SpreadsheetSectionParser.parse(wb, props);
            assertTrue(out.sections().size() == 1);
            assertTrue(out.sections().get(0).text().contains("HT-001")
                    || out.sections().get(0).text().contains("10000"));
            assertTrue(!out.warnings().isEmpty());
        }
    }

    @Test
    void joinCellsKeepsMiddleEmptyColumns() {
        java.util.Map<Integer, String> cells = new java.util.TreeMap<>();
        cells.put(3, "欠款原因");
        cells.put(6, "谈判进度");
        String line = SpreadsheetStreamingXlsxParser.joinCells(cells, 200);
        // 0..2 空列保留，避免「谈判进度」贴到「欠款原因」旁导致串列
        assertTrue(line.startsWith("\t\t\t欠款原因"), line);
        assertTrue(line.contains("欠款原因\t\t\t谈判进度"), line);
    }
}
