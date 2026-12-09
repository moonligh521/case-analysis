package com.moonligh.caseanalysis.infra.docparse;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

class PageElementElevatorTest {

    @Test
    void elevatesRegionTableWithMarkdown() {
        String md = "| 品名 | 数量 |\n| --- | --- |\n| 钢材 | 10 |";
        RecognitionResult r = RecognitionResult.builder()
                .status(RecognizeJobStatus.SUCCESS)
                .pages(List.of(RecognizedPage.builder()
                        .pageNo(1)
                        .route(PageRoute.IMAGE)
                        .status(PageRecognizeStatus.SUCCESS)
                        .layoutKind(PageLayoutKind.MIXED)
                        .mergedText(md)
                        .regions(List.of(PageRegion.builder()
                                .regionId("r1")
                                .pageNo(1)
                                .kind(PageLayoutKind.TABLE)
                                .bboxX(0.1)
                                .bboxY(0.2)
                                .bboxW(0.8)
                                .bboxH(0.4)
                                .confidence(0.9)
                                .text(md)
                                .status(PageRecognizeStatus.SUCCESS)
                                .build()))
                        .build()))
                .build();
        List<PageElement> els = PageElementElevator.elevate(r);
        assertEquals(1, els.size());
        assertEquals(PageLayoutKind.TABLE, els.get(0).getKind());
        assertEquals(md, els.get(0).getTableMarkdown());
        assertEquals("r1", els.get(0).getElementId());
    }

    @Test
    void elevatesSheetSectionWithoutRegions() {
        String md = "| A | B |\n| --- | --- |\n| 1 | 2 |";
        RecognitionResult r = RecognitionResult.builder()
                .status(RecognizeJobStatus.SUCCESS)
                .pages(List.of(RecognizedPage.builder()
                        .pageNo(1)
                        .route(PageRoute.TEXT)
                        .status(PageRecognizeStatus.SUCCESS)
                        .layoutKind(PageLayoutKind.TABLE)
                        .mergedText(md)
                        .build()))
                .build();
        List<PageElement> els = PageElementElevator.elevate(r);
        assertEquals(1, els.size());
        assertEquals(PageLayoutKind.TABLE, els.get(0).getKind());
        assertTrue(els.get(0).getTableMarkdown().contains("| A |"));
    }

    @Test
    void skipsPlainPagesWithoutRegions() {
        RecognitionResult r = RecognitionResult.builder()
                .status(RecognizeJobStatus.SUCCESS)
                .pages(List.of(RecognizedPage.builder()
                        .pageNo(1)
                        .route(PageRoute.TEXT)
                        .status(PageRecognizeStatus.SUCCESS)
                        .layoutKind(PageLayoutKind.PLAIN_TEXT)
                        .mergedText("普通合同条款若干。")
                        .build()))
                .build();
        assertTrue(PageElementElevator.elevate(r).isEmpty());
    }

    @Test
    void photoStampUsesPreviewAsset() {
        RecognitionResult r = RecognitionResult.builder()
                .status(RecognizeJobStatus.SUCCESS)
                .pagePreviewUrls(Map.of(2, "https://example/p2.png"))
                .pages(List.of(RecognizedPage.builder()
                        .pageNo(2)
                        .route(PageRoute.IMAGE)
                        .status(PageRecognizeStatus.SUCCESS)
                        .layoutKind(PageLayoutKind.PHOTO_STAMP)
                        .mergedText("印章：某某公司")
                        .build()))
                .build();
        List<PageElement> els = PageElementElevator.elevate(r);
        assertEquals(1, els.size());
        assertEquals("https://example/p2.png", els.get(0).getAssetUrl());
        assertFalse(els.get(0).getText().isBlank());
    }
}
