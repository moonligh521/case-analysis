package com.moonligh.caseanalysis.service.p01p02;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assertions.assertNotEquals;

import java.util.List;
import org.junit.jupiter.api.Test;

class P01MaterialExtractionServiceTest {

    private final P01MaterialExtractionService extraction = new P01MaterialExtractionService();

    @Test
    void p01ProducesOnlyPageQualityWithoutSemanticFieldCandidates() {
        var page = new P01MaterialExtractionService.ConfirmedPage(
                1, "甲方签订采购合同，合同总价1280000元。", "SUCCESS");

        var first = extraction.extractConfirmed(
                "case-1", "material-1", "采购合同.pdf", List.of(page));
        var replay = extraction.extractConfirmed(
                "case-1", "material-1", "采购合同.pdf", List.of(page));

        assertEquals(first, replay);
        assertTrue(first.candidates().isEmpty());
        assertTrue(first.anchors().isEmpty());
        assertEquals(1, first.pageQualities().size());
    }

    @Test
    void pageRecognitionStatusChangesP01Quality() {
        var before = extraction.extractConfirmed("case-1", "material-1", "采购合同.pdf", List.of(
                new P01MaterialExtractionService.ConfirmedPage(
                        1, "合同总价1280000元", "SUCCESS")));
        var after = extraction.extractConfirmed("case-1", "material-1", "采购合同.pdf", List.of(
                new P01MaterialExtractionService.ConfirmedPage(
                        1, "合同总价1280000元", "FAILED")));

        assertNotEquals(before.pageQualities(), after.pageQualities());
    }
}
