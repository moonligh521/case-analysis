package com.moonligh.caseanalysis.infra.docparse;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class PageOcrExecutorBandPatchTest {

    @Test
    void needsStampDatePatchOnLastPageWithoutDate() {
        RecognizedPage page = RecognizedPage.builder()
                .pageNo(10)
                .route(PageRoute.IMAGE)
                .status(PageRecognizeStatus.SUCCESS)
                .mergedText("甲方盖章确认")
                .layoutKind(PageLayoutKind.PHOTO_STAMP)
                .build();
        assertTrue(PageOcrExecutor.needsStampDatePatch(page, 10, 10));
    }

    @Test
    void skipsStampDatePatchWhenDatePresent() {
        RecognizedPage page = RecognizedPage.builder()
                .pageNo(10)
                .route(PageRoute.IMAGE)
                .status(PageRecognizeStatus.SUCCESS)
                .mergedText("甲方盖章 2024年1月2日")
                .layoutKind(PageLayoutKind.PHOTO_STAMP)
                .build();
        assertFalse(PageOcrExecutor.needsStampDatePatch(page, 10, 10));
    }
}
