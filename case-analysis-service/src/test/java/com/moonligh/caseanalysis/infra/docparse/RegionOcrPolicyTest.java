package com.moonligh.caseanalysis.infra.docparse;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.moonligh.caseanalysis.infra.ocr.OcrProperties;
import java.util.List;
import org.junit.jupiter.api.Test;

class RegionOcrPolicyTest {

    @Test
    void acceptsHeuristicMixedWithoutVlBoxesWhenEnabled() {
        OcrProperties props = new OcrProperties();
        props.setLayoutAwareEnabled(true);
        props.setRegionOcrEnabled(true);
        props.setRegionOcrHeuristicEnabled(true);
        props.setLayoutMinConfidence(0.55);
        PageLayoutAnalyzer.Guess mixed = new PageLayoutAnalyzer.Guess(PageLayoutKind.MIXED, 0.9);
        assertTrue(RegionOcrPolicy.shouldTryRegionOcr(mixed, null, props));
    }

    @Test
    void rejectsPlainTextHighConfidenceWithoutVl() {
        OcrProperties props = new OcrProperties();
        props.setLayoutAwareEnabled(true);
        props.setRegionOcrEnabled(true);
        props.setRegionOcrHeuristicEnabled(true);
        assertFalse(RegionOcrPolicy.shouldTryRegionOcr(
                new PageLayoutAnalyzer.Guess(PageLayoutKind.PLAIN_TEXT, 0.9), null, props));
    }

    @Test
    void heuristicCanBeDisabled() {
        OcrProperties props = new OcrProperties();
        props.setLayoutAwareEnabled(true);
        props.setRegionOcrEnabled(true);
        props.setRegionOcrHeuristicEnabled(false);
        assertFalse(RegionOcrPolicy.shouldTryRegionOcr(
                new PageLayoutAnalyzer.Guess(PageLayoutKind.MIXED, 0.9), null, props));
    }

    @Test
    void acceptsVlBoxesEvenIfUnknownLayout() {
        OcrProperties props = new OcrProperties();
        PageLayoutAnalyzer.Guess unknown =
                new PageLayoutAnalyzer.Guess(PageLayoutKind.UNKNOWN, 0.0);
        List<PageLayoutVlAnalyzer.RegionBox> boxes = List.of(
                new PageLayoutVlAnalyzer.RegionBox(PageLayoutKind.TABLE, 0, 0, 1, 0.4),
                new PageLayoutVlAnalyzer.RegionBox(PageLayoutKind.CHAT_SCREENSHOT, 0, 0.5, 1, 0.4));
        assertTrue(RegionOcrPolicy.shouldTryRegionOcr(unknown, boxes, props));
    }

    @Test
    void partialMergeFallsBackWhenWholePageFallbackEnabled() {
        OcrProperties props = new OcrProperties();
        props.setRegionFallbackWholePage(true);
        assertFalse(RegionOcrPolicy.acceptPartialMerge(1, 3, props));
        assertTrue(RegionOcrPolicy.acceptPartialMerge(3, 3, props));
    }

    @Test
    void partialMergeKeptOnlyIfFallbackDisabled() {
        OcrProperties props = new OcrProperties();
        props.setRegionFallbackWholePage(false);
        assertTrue(RegionOcrPolicy.acceptPartialMerge(1, 3, props));
    }
}
