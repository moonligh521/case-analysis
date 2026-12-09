package com.moonligh.caseanalysis.infra.docparse;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

class RepeatedScanToolAnalyzerTest {

    @Test
    void highFrequencyCamScannerOnlyInHeaderNote() {
        List<RecognizedPage> pages = new ArrayList<>();
        for (int i = 1; i <= 20; i++) {
            pages.add(RecognizedPage.builder()
                    .pageNo(i)
                    .route(PageRoute.IMAGE)
                    .status(PageRecognizeStatus.SUCCESS)
                    .nativeText("扫描全能王\nCreated")
                    .ocrText("扫描全能王 合同金额60000元")
                    .mergedText("合同金额60000元")
                    .build());
        }
        List<String> notes = RepeatedScanToolAnalyzer.headerNotes(pages, 20);
        assertEquals(1, notes.size());
        assertTrue(notes.get(0).startsWith("扫描全能王"));
        assertTrue(notes.get(0).contains("正文中已省略"));
        assertFalse(notes.get(0).contains("\n【第"));
    }

    @Test
    void rareMentionDoesNotCreateHeader() {
        List<RecognizedPage> pages = List.of(
                RecognizedPage.builder()
                        .pageNo(1)
                        .route(PageRoute.TEXT)
                        .status(PageRecognizeStatus.SUCCESS)
                        .mergedText("正文无水印")
                        .ocrText("正文无水印")
                        .build(),
                RecognizedPage.builder()
                        .pageNo(2)
                        .route(PageRoute.IMAGE)
                        .status(PageRecognizeStatus.SUCCESS)
                        .ocrText("扫描全能王")
                        .mergedText("其他内容一二三四五六七八")
                        .build());
        assertTrue(RepeatedScanToolAnalyzer.headerNotes(pages, 20).isEmpty());
    }
}
