package com.moonligh.caseanalysis.infra.docparse;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import org.junit.jupiter.api.Test;

class RegionMergeTest {

    @Test
    void mergesRegionsInReadingOrderWithKindHeaders() {
        List<PageRegion> regions = List.of(
                PageRegion.builder()
                        .regionId("r1")
                        .pageNo(1)
                        .kind(PageLayoutKind.TABLE)
                        .bboxX(0)
                        .bboxY(0)
                        .bboxW(1)
                        .bboxH(0.4)
                        .text("| a | b |\n| 1 | 2 |")
                        .status(PageRecognizeStatus.SUCCESS)
                        .build(),
                PageRegion.builder()
                        .regionId("r2")
                        .pageNo(1)
                        .kind(PageLayoutKind.CHAT_SCREENSHOT)
                        .bboxX(0)
                        .bboxY(0.5)
                        .bboxW(1)
                        .bboxH(0.4)
                        .text("甲：你好\n乙：收到")
                        .status(PageRecognizeStatus.SUCCESS)
                        .build());
        String merged = RegionMerge.merge(regions);
        assertTrue(merged.contains("【区TABLE】"));
        assertTrue(merged.contains("【区CHAT_SCREENSHOT】"));
        assertTrue(merged.indexOf("【区TABLE】") < merged.indexOf("【区CHAT_SCREENSHOT】"));
        assertTrue(merged.contains("你好"));
    }

    @Test
    void skipsFailedEmptyRegions() {
        List<PageRegion> regions = List.of(
                PageRegion.builder()
                        .regionId("r1")
                        .pageNo(1)
                        .kind(PageLayoutKind.PLAIN_TEXT)
                        .text("")
                        .status(PageRecognizeStatus.UNREADABLE)
                        .build(),
                PageRegion.builder()
                        .regionId("r2")
                        .pageNo(1)
                        .kind(PageLayoutKind.FORM_RECEIPT)
                        .text("金额：100")
                        .status(PageRecognizeStatus.SUCCESS)
                        .build());
        String merged = RegionMerge.merge(regions);
        assertEquals("【区FORM_RECEIPT】\n金额：100", merged.trim());
    }
}
