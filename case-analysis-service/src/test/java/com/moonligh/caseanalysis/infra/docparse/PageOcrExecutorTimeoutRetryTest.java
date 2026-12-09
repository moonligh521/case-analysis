package com.moonligh.caseanalysis.infra.docparse;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class PageOcrExecutorTimeoutRetryTest {

    @Test
    void firstPagesArePriority() {
        var job = new PageOcrExecutor.OcrJob(
                0, 3, PageRoute.IMAGE, "", NativeTextQualityScorer.Quality.EMPTY, new byte[0]);
        assertTrue(PageOcrExecutor.isPriorityTimeoutPage(job, 50));
    }

    @Test
    void midPagesWithoutHintsAreNotPriority() {
        var job = new PageOcrExecutor.OcrJob(
                20, 21, PageRoute.IMAGE, "普通正文段落", NativeTextQualityScorer.Quality.EMPTY, new byte[0]);
        assertFalse(PageOcrExecutor.isPriorityTimeoutPage(job, 50));
    }

    @Test
    void stampPagesArePriority() {
        var job = new PageOcrExecutor.OcrJob(
                15, 16, PageRoute.IMAGE, "本合同盖章确认", NativeTextQualityScorer.Quality.THIN, new byte[0]);
        assertTrue(PageOcrExecutor.isPriorityTimeoutPage(job, 50));
    }

    @Test
    void midTablePagesArePriority() {
        var job = new PageOcrExecutor.OcrJob(
                20,
                21,
                PageRoute.IMAGE,
                "设备清单\n序号\t名称\t数量\t单价\t金额",
                NativeTextQualityScorer.Quality.THIN,
                new byte[0]);
        assertTrue(PageOcrExecutor.isPriorityTimeoutPage(job, 50));
        assertTrue(PageOcrExecutor.looksLikeTableNative(job.nativeText()));
    }
}
